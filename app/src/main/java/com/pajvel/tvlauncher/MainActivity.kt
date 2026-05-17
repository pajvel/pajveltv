@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.animation.ExperimentalAnimationApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)

package com.pajvel.tvlauncher

import android.content.Context
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.foundation.lazy.grid.TvGridCells
import androidx.tv.foundation.lazy.grid.TvLazyVerticalGrid
import androidx.tv.foundation.lazy.grid.items
import androidx.tv.foundation.lazy.list.TvLazyRow
import androidx.tv.foundation.lazy.list.items
import androidx.tv.material3.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

// ──────────────────────────────────────────────
// Data model and SharedPreferences
// ──────────────────────────────────────────────
data class AppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable?
)

enum class ThemeMode { LIGHT, DARK, AUTO }

object Prefs {
    private const val PREFS_NAME = "TvLauncherPrefs"
    private const val KEY_APPS = "home_apps"
    private const val KEY_THEME = "app_theme"

    fun loadHomeApps(context: Context): List<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val str = prefs.getString(KEY_APPS, "") ?: ""
        return if (str.isEmpty()) emptyList() else str.split(",")
    }

    fun saveHomeApps(context: Context, apps: List<String>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_APPS, apps.joinToString(",")).apply()
    }

    fun loadTheme(context: Context): ThemeMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val name = prefs.getString(KEY_THEME, ThemeMode.AUTO.name) ?: ThemeMode.AUTO.name
        return try { ThemeMode.valueOf(name) } catch (e: Exception) { ThemeMode.AUTO }
    }

    fun saveTheme(context: Context, theme: ThemeMode) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_THEME, theme.name).apply()
    }
}

// ──────────────────────────────────────────────
// Color palettes & Themes
// ──────────────────────────────────────────────
data class LauncherColors(
    val bg: Color,
    val ink: Color,
    val card: Color,
    val cardBg: Color,
    val accent: Color
)

val LightColors = LauncherColors(
    bg = Color(0xFFE4E3E0),
    ink = Color(0xFF141414),
    card = Color.White,
    cardBg = Color(0xFFFAFAFA),
    accent = Color.Black
)

val DarkColors = LauncherColors(
    bg = Color(0xFF0F0F0F),
    ink = Color(0xFFE0E0E0),
    card = Color(0xFF1A1A1A),
    cardBg = Color(0xFF222222),
    accent = Color.White
)

val LocalLauncherColors = staticCompositionLocalOf { LightColors }

// ──────────────────────────────────────────────
// Activity
// ──────────────────────────────────────────────
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val allApps = loadInstalledApps()
        setContent {
            LauncherScreen(
                allApps = allApps,
                onLaunchApp = { pkg -> launchApp(pkg) },
                onOpenSettings = { openSettings() }
            )
        }
    }

    private fun loadInstalledApps(): List<AppInfo> {
        val pm = packageManager
        val myPackage = packageName

        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val leanbackIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)

        val standardApps = pm.queryIntentActivities(mainIntent, 0)
        val leanbackApps = pm.queryIntentActivities(leanbackIntent, 0)

        val seen = mutableSetOf<String>()
        val result = mutableListOf<AppInfo>()

        for (ri in (leanbackApps + standardApps)) {
            val pkg = ri.activityInfo.packageName
            if (pkg == myPackage) continue
            if (!seen.add(pkg)) continue
            result.add(
                AppInfo(
                    packageName = pkg,
                    label = ri.loadLabel(pm).toString(),
                    icon = ri.loadIcon(pm)
                )
            )
        }
        return result.sortedBy { it.label.lowercase() }
    }

    private fun launchApp(packageName: String) {
        val intent = packageManager.getLaunchIntentForPackage(packageName)
            ?: packageManager.getLeanbackLaunchIntentForPackage(packageName)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            startActivity(intent)
        } else {
            Toast.makeText(this, "Cannot open $packageName", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSettings() {
        startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
    }
}

// ══════════════════════════════════════════════
// COMPOSE UI
// ══════════════════════════════════════════════

@Composable
fun LauncherScreen(
    allApps: List<AppInfo>,
    onLaunchApp: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current

    // Splash Screen logic
    var isBooting by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(1200) // 1.2s boot screen
        isBooting = false
    }

    // Persistent Home Apps
    var homeAppPackages by remember {
        val saved = Prefs.loadHomeApps(context)
        val initial = if (saved.isNotEmpty()) saved else allApps.take(7).map { it.packageName }
        mutableStateOf(initial.toList())
    }

    // Keep the exact order defined by homeAppPackages
    val homeApps by remember(homeAppPackages, allApps) {
        derivedStateOf {
            homeAppPackages.mapNotNull { pkg -> allApps.find { it.packageName == pkg } }
        }
    }

    var focusedApp by remember { mutableStateOf<AppInfo?>(null) }
    var moveModeApp by remember { mutableStateOf<String?>(null) }
    var isLibraryOpen by remember { mutableStateOf(false) }

    val moveFocusRequester = remember { FocusRequester() }
    val coroutineScope = rememberCoroutineScope()

    // ── Trap Back Button ──────────────────────
    // Trap the back button ALWAYS at the root so the Launcher doesn't exit to YaOS
    BackHandler(enabled = true) {
        if (moveModeApp != null && !isLibraryOpen) {
            moveModeApp = null
        } else if (isLibraryOpen) {
            isLibraryOpen = false
        }
        // If nothing is open, we simply swallow the back press, preventing exit.
    }

    // Theme & Clock Polling
    var currentTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var networkIcon by remember { mutableStateOf(Icons.Default.WifiOff) }
    var networkAlpha by remember { mutableStateOf(0.4f) }
    var themeMode by remember { mutableStateOf(Prefs.loadTheme(context)) }

    LaunchedEffect(Unit) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        while (true) {
            currentTime = System.currentTimeMillis()

            val activeNetwork = cm.activeNetwork
            val caps = cm.getNetworkCapabilities(activeNetwork)
            if (caps != null) {
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    networkIcon = Icons.Default.VpnKey
                    networkAlpha = 1f
                } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                    networkIcon = Icons.Default.SettingsEthernet
                    networkAlpha = 1f
                } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    networkIcon = Icons.Default.Wifi
                    networkAlpha = 1f
                } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                    networkIcon = Icons.Default.CellTower
                    networkAlpha = 1f
                } else {
                    networkIcon = Icons.Default.WifiOff
                    networkAlpha = 0.4f
                }
            } else {
                networkIcon = Icons.Default.WifiOff
                networkAlpha = 0.4f
            }

            delay(1000)
        }
    }

    // Determine target Theme Colors based on time or manual override
    val isNight by remember(currentTime) {
        derivedStateOf {
            val cal = Calendar.getInstance()
            cal.timeInMillis = currentTime
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            hour >= 23 || hour < 8
        }
    }

    val currentColors by remember(themeMode, isNight) {
        derivedStateOf {
            when (themeMode) {
                ThemeMode.LIGHT -> LightColors
                ThemeMode.DARK -> DarkColors
                ThemeMode.AUTO -> if (isNight) DarkColors else LightColors
            }
        }
    }

    val timeStr = remember(currentTime) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(currentTime))
    }
    val dateStr = remember(currentTime) {
        SimpleDateFormat("EEEE, MMMM d", Locale.ENGLISH).format(Date(currentTime))
    }

    // Pass the calculated theme into the UI tree
    CompositionLocalProvider(LocalLauncherColors provides currentColors) {
        val colors = LocalLauncherColors.current
        val animatedBg by animateColorAsState(targetValue = colors.bg, animationSpec = tween(500))

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(animatedBg)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                TopBar(
                    timeStr = timeStr,
                    dateStr = dateStr,
                    networkIcon = networkIcon,
                    networkAlpha = networkAlpha,
                    themeMode = themeMode,
                    onOpenSettings = onOpenSettings,
                    onThemeChange = { nextTheme ->
                        themeMode = nextTheme
                        Prefs.saveTheme(context, nextTheme)
                    },
                    onOpenLibrary = { isLibraryOpen = true }
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 48.dp),
                    contentAlignment = Alignment.BottomStart
                ) {
                    FocusedAppInfo(app = focusedApp, isMoving = moveModeApp != null)
                }

                Spacer(modifier = Modifier.height(24.dp))
                AppRibbon(
                    apps = homeApps,
                    moveModeApp = moveModeApp,
                    moveFocusRequester = moveFocusRequester,
                    onAppFocused = { focusedApp = it },
                    onLaunchApp = onLaunchApp,
                    onMoveApp = { pkg, direction ->
                        val list = homeAppPackages.toMutableList()
                        val idx = list.indexOf(pkg)
                        if (idx >= 0) {
                            val newIdx = idx + direction
                            if (newIdx in list.indices) {
                                java.util.Collections.swap(list, idx, newIdx)
                                homeAppPackages = list
                                Prefs.saveHomeApps(context, list)
                                // Refocus on our moving card so it visually snaps tracking!
                                coroutineScope.launch {
                                    delay(50)
                                    moveFocusRequester.requestFocus()
                                }
                            }
                        }
                    },
                    onToggleMoveMode = { pkg ->
                        moveModeApp = if (moveModeApp == pkg) null else pkg
                    }
                )

                Footer()
            }

            // ── Splash Screen Overlay ────────────────
            AnimatedVisibility(
                visible = isBooting,
                enter = fadeIn(),
                exit = fadeOut(tween(600)),
                modifier = Modifier.zIndex(100f)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(animatedBg),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        androidx.compose.material3.Icon(
                            imageVector = Icons.Default.RocketLaunch,
                            contentDescription = null,
                            modifier = Modifier.size(96.dp),
                            tint = colors.accent
                        )
                        Spacer(modifier = Modifier.height(32.dp))
                        androidx.compose.material3.Text(
                            text = "pajvelTV OS",
                            fontSize = 48.sp,
                            fontWeight = FontWeight.Black,
                            color = colors.ink,
                            letterSpacing = 6.sp
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        androidx.compose.material3.Text(
                            text = "INITIALIZING CORE SYSTEMS...",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.ink.copy(alpha = 0.5f),
                            letterSpacing = 4.sp
                        )
                    }
                }
            }

            // ── Library Modal ────────────────────
            if (isLibraryOpen) {
                androidx.compose.ui.window.Dialog(
                    onDismissRequest = { isLibraryOpen = false },
                    properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
                ) {
                    LibraryModal(
                        allApps = allApps,
                        homeAppPackages = homeAppPackages.toSet(),
                        onToggle = { pkg ->
                            val list = homeAppPackages.toMutableList()
                            if (list.contains(pkg)) {
                                list.remove(pkg)
                            } else {
                                list.add(pkg)
                            }
                            homeAppPackages = list
                            Prefs.saveHomeApps(context, list)
                        },
                        onClose = { isLibraryOpen = false }
                    )
                }
            }
        }
    }
}

// ──────────────────────────────────────────────
// TOP BAR
// ──────────────────────────────────────────────
@Composable
fun TopBar(
    timeStr: String,
    dateStr: String,
    networkIcon: ImageVector,
    networkAlpha: Float,
    themeMode: ThemeMode,
    onOpenSettings: () -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onOpenLibrary: () -> Unit
) {
    val colors = LocalLauncherColors.current
    val context = LocalContext.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 40.dp, vertical = 32.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Text(
                    text = timeStr,
                    fontSize = 48.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.ink,
                    letterSpacing = (-2).sp
                )
                Spacer(modifier = Modifier.width(16.dp))
                androidx.compose.material3.Icon(
                    imageVector = networkIcon,
                    contentDescription = "Network Status",
                    tint = colors.ink.copy(alpha = networkAlpha),
                    modifier = Modifier.size(24.dp)
                )
            }
            androidx.compose.material3.Text(
                text = dateStr.uppercase(),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = colors.ink.copy(alpha = 0.3f),
                letterSpacing = 3.sp
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TopBarButton(
                icon = Icons.Default.Settings,
                alwaysAccent = false,
                onClick = onOpenSettings
            )
            TopBarButton(
                icon = when (themeMode) {
                    ThemeMode.LIGHT -> Icons.Default.LightMode
                    ThemeMode.DARK -> Icons.Default.DarkMode
                    ThemeMode.AUTO -> Icons.Default.BrightnessAuto
                },
                alwaysAccent = false,
                onClick = {
                    val next = when (themeMode) {
                        ThemeMode.AUTO -> ThemeMode.DARK
                        ThemeMode.DARK -> ThemeMode.LIGHT
                        ThemeMode.LIGHT -> ThemeMode.AUTO
                    }
                    onThemeChange(next)
                    Toast.makeText(context, "Theme: ${next.name}", Toast.LENGTH_SHORT).show()
                }
            )
            TopBarButton(
                icon = Icons.Default.GridView,
                alwaysAccent = true,
                onClick = onOpenLibrary
            )
        }
    }
}

@Composable
fun TopBarButton(
    icon: ImageVector,
    alwaysAccent: Boolean,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val colors = LocalLauncherColors.current

    Surface(
        onClick = onClick,
        modifier = Modifier
            .size(56.dp)
            .onFocusChanged { isFocused = it.isFocused },
        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.15f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (alwaysAccent) colors.accent else colors.card.copy(alpha = 0.6f),
            focusedContainerColor = colors.accent
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(elevationColor = colors.accent.copy(alpha = 0.2f), elevation = 12.dp)
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(border = BorderStroke(2.dp, colors.accent), shape = CircleShape)
        )
    ) {
        val iconTint = if (isFocused || alwaysAccent) {
            // Revert the icon color relative to accent
            colors.bg
        } else {
            colors.ink
        }

        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            androidx.compose.material3.Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

// ──────────────────────────────────────────────
// FOCUSED APP INFO
// ──────────────────────────────────────────────
@Composable
fun FocusedAppInfo(app: AppInfo?, isMoving: Boolean) {
    val colors = LocalLauncherColors.current

    AnimatedContent(
        targetState = app,
        transitionSpec = {
            (fadeIn(tween(250)) + slideInVertically { it / 4 }) togetherWith
                    (fadeOut(tween(150)) + slideOutVertically { -it / 4 })
        },
        label = "focusedApp"
    ) { currentApp ->
        Column(modifier = Modifier.padding(bottom = 32.dp)) {
            androidx.compose.material3.Text(
                text = currentApp?.label ?: "Welcome",
                fontSize = 72.sp,
                fontWeight = FontWeight.Bold,
                color = colors.ink,
                letterSpacing = (-3).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.accent)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    androidx.compose.material3.Text(
                        text = if (isMoving) "MOVE MODE" else "4K HDR",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.bg,
                        letterSpacing = 2.sp
                    )
                }
                androidx.compose.material3.Text(
                    text = if (isMoving) "Use Left/Right to Reorder • Enter to Finish" else ((currentApp?.packageName?.substringAfterLast(".")
                        ?.replaceFirstChar { it.uppercase() }
                        ?: "System") + " • 2026"),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.ink.copy(alpha = 0.5f),
                    letterSpacing = 3.sp
                )
            }
        }
    }
}

// ──────────────────────────────────────────────
// APP RIBBON
// ──────────────────────────────────────────────
@Composable
fun AppRibbon(
    apps: List<AppInfo>,
    moveModeApp: String?,
    moveFocusRequester: FocusRequester,
    onAppFocused: (AppInfo?) -> Unit,
    onLaunchApp: (String) -> Unit,
    onMoveApp: (String, Int) -> Unit,
    onToggleMoveMode: (String) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
    ) {
        TvLazyRow(
            contentPadding = PaddingValues(horizontal = 64.dp, vertical = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(apps, key = { it.packageName }) { app ->
                val isMoving = moveModeApp == app.packageName
                val modifier = if (isMoving) Modifier.focusRequester(moveFocusRequester) else Modifier
                
                AppCard(
                    modifier = modifier,
                    app = app,
                    isMoving = isMoving,
                    onAppFocused = onAppFocused,
                    onClick = {
                        if (moveModeApp != null) {
                            onToggleMoveMode(app.packageName)
                        } else {
                            onLaunchApp(app.packageName)
                        }
                    },
                    onLongClick = { onToggleMoveMode(app.packageName) },
                    onMove = { dir -> onMoveApp(app.packageName, dir) }
                )
            }
        }
    }
}

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    app: AppInfo,
    isMoving: Boolean,
    onAppFocused: (AppInfo) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMove: (Int) -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val colors = LocalLauncherColors.current

    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier
            .width(280.dp)
            .height(180.dp)
            .onPreviewKeyEvent { event ->
                // Trap D-Pad actions if we are moving this app
                if (isMoving && event.type == KeyEventType.KeyDown) {
                    when (event.key.nativeKeyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> { onMove(-1); return@onPreviewKeyEvent true }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> { onMove(1); return@onPreviewKeyEvent true }
                        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> return@onPreviewKeyEvent true
                    }
                }
                false
            }
            .onFocusChanged { state ->
                isFocused = state.isFocused
                if (state.isFocused) {
                    onAppFocused(app)
                }
            },
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(28.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.card,
            focusedContainerColor = colors.card
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(elevationColor = colors.accent.copy(alpha = if (isMoving) 0.5f else 0.25f), elevation = if (isMoving) 30.dp else 20.dp)
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(
                border = BorderStroke(if (isMoving) 5.dp else 3.dp, colors.accent),
                shape = RoundedCornerShape(28.dp)
            )
        )
    ) {
        val alphaAnim by animateFloatAsState(targetValue = if (isMoving) 0.7f else 1f, tween(300))
        Box(modifier = Modifier.fillMaxSize().alpha(alphaAnim)) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                val iconScale by animateFloatAsState(
                    targetValue = if (isFocused) 1.15f else 1f,
                    animationSpec = tween(200), label = "iconScale"
                )

                if (app.icon != null) {
                    val bitmap = remember(app.icon) {
                        try {
                            drawableToBitmap(app.icon).asImageBitmap()
                        } catch (e: Exception) { null }
                    }
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = app.label,
                            modifier = Modifier
                                .size(64.dp)
                                .scale(iconScale)
                                .clip(RoundedCornerShape(16.dp))
                        )
                    }
                } else {
                    androidx.compose.material3.Icon(
                        imageVector = Icons.Default.Apps,
                        contentDescription = app.label,
                        modifier = Modifier
                            .size(64.dp)
                            .scale(iconScale),
                        tint = if (isFocused) colors.ink else colors.ink.copy(alpha = 0.4f)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                androidx.compose.material3.Text(
                    text = app.label.uppercase(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.ink.copy(alpha = if (isFocused) 1f else 0.5f),
                    letterSpacing = 3.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 22.dp, end = 26.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (isFocused) colors.accent else colors.ink.copy(alpha = 0.1f))
            )

            // Reorder arrows indicator
            if (isMoving) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).align(Alignment.Center),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    androidx.compose.material3.Icon(Icons.Default.ArrowBack, null, tint = colors.accent.copy(alpha=0.5f), modifier = Modifier.size(24.dp))
                    androidx.compose.material3.Icon(Icons.Default.ArrowForward, null, tint = colors.accent.copy(alpha=0.5f), modifier = Modifier.size(24.dp))
                }
            }
        }
    }
}

// ──────────────────────────────────────────────
// FOOTER
// ──────────────────────────────────────────────
@Composable
fun Footer() {
    val colors = LocalLauncherColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.card.copy(alpha = 0.25f))
            .padding(horizontal = 48.dp, vertical = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf("AI", "TATTOO", "CYBER", "TECH").forEach { tag ->
                androidx.compose.material3.Text(
                    text = tag,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Black,
                    color = colors.ink.copy(alpha = 0.5f),
                    letterSpacing = 2.sp
                )
            }
        }
        androidx.compose.material3.Text(
            text = "pajvelTV OS",
            fontSize = 11.sp,
            fontWeight = FontWeight.Black,
            color = colors.ink.copy(alpha = 0.5f),
            letterSpacing = 3.sp
        )
        androidx.compose.material3.Text(
            text = "FUTURISTIC OS v1.4",
            fontSize = 9.sp,
            fontWeight = FontWeight.Black,
            color = colors.ink.copy(alpha = 0.3f),
            letterSpacing = 2.sp
        )
    }
}

// ──────────────────────────────────────────────
// LIBRARY MODAL
// ──────────────────────────────────────────────
@Composable
fun LibraryModal(
    allApps: List<AppInfo>,
    homeAppPackages: Set<String>,
    onToggle: (String) -> Unit,
    onClose: () -> Unit
) {
    val colors = LocalLauncherColors.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.7f)),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .fillMaxHeight(0.9f)
                .clip(RoundedCornerShape(48.dp))
                .background(colors.bg)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 48.dp, end = 48.dp, top = 48.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        androidx.compose.material3.Text(
                            text = "Library",
                            fontSize = 56.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.ink,
                            letterSpacing = (-2).sp
                        )
                        androidx.compose.material3.Text(
                            text = "MANAGE YOUR WORKSPACE",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.ink.copy(alpha = 0.4f),
                            letterSpacing = 4.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    Surface(
                        onClick = onClose,
                        shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = colors.card,
                            focusedContainerColor = colors.accent,
                            contentColor = colors.ink,
                            focusedContentColor = colors.bg
                        ),
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            androidx.compose.material3.Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Close",
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                }

                TvLazyVerticalGrid(
                    columns = TvGridCells.Fixed(4),
                    contentPadding = PaddingValues(start = 48.dp, end = 48.dp, bottom = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(allApps) { app ->
                        LibraryAppCard(
                            app = app,
                            isAdded = app.packageName in homeAppPackages,
                            onClick = { onToggle(app.packageName) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LibraryAppCard(
    app: AppInfo,
    isAdded: Boolean,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val colors = LocalLauncherColors.current

    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.9f)
            .onFocusChanged { isFocused = it.isFocused },
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(32.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.cardBg,
            focusedContainerColor = colors.card
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = Glow(elevationColor = colors.accent.copy(alpha = 0.15f), elevation = 12.dp)
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(border = BorderStroke(3.dp, colors.accent), shape = RoundedCornerShape(32.dp))
        )
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxSize().padding(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isFocused) colors.ink.copy(alpha = 0.05f) else colors.cardBg.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center
            ) {
                if (app.icon != null) {
                    val bitmap = remember(app.icon) {
                        try { drawableToBitmap(app.icon).asImageBitmap() } catch (e: Exception) { null }
                    }
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = app.label,
                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                        )
                    }
                } else {
                    androidx.compose.material3.Icon(
                        imageVector = Icons.Default.Apps,
                        contentDescription = app.label,
                        modifier = Modifier.size(36.dp),
                        tint = colors.ink
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            androidx.compose.material3.Text(
                text = app.label,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )

            androidx.compose.material3.Text(
                text = app.packageName.substringAfterLast(".").uppercase(),
                fontSize = 9.sp,
                fontWeight = FontWeight.Black,
                color = colors.ink.copy(alpha = 0.4f),
                letterSpacing = 2.sp,
                modifier = Modifier.padding(top = 4.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (isAdded) colors.accent else colors.ink.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.material3.Icon(
                    imageVector = if (isAdded) Icons.Default.Check else Icons.Default.Add,
                    contentDescription = if (isAdded) "Remove" else "Add",
                    tint = if (isAdded) colors.bg else colors.ink.copy(alpha = 0.6f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

fun drawableToBitmap(drawable: Drawable): Bitmap {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        return drawable.bitmap
    }
    val width = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else 64
    val height = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else 64
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bitmap
}
