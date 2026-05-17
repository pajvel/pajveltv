package com.pajvel.tvlauncher

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * LauncherService — AccessibilityService that intercepts the HOME button.
 *
 * Behavior:
 *   • Single press  → brings pajvelTV Launcher (MainActivity) to foreground
 *   • Double press  → opens the Yandex OS launcher (ru.yandex.tv.launcher)
 *     (within a 500ms window)
 *
 * The user must manually enable this service in:
 *   Settings → Accessibility → pajvelTV OS
 */
class LauncherService : AccessibilityService() {

    companion object {
        private const val TAG = "LauncherService"
        private const val DOUBLE_CLICK_THRESHOLD_MS = 200L
        private const val YANDEX_LAUNCHER_PACKAGE = "ru.yandex.tv.launcher"
    }

    private val handler = Handler(Looper.getMainLooper())
    private var lastHomeTimestamp = 0L
    private var pendingSingleClick: Runnable? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.d(TAG, "LauncherService connected")

        // Ensure we request key event filtering
        val info = serviceInfo ?: AccessibilityServiceInfo()
        info.flags = info.flags or
                AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        serviceInfo = info
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_HOME) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                val now = System.currentTimeMillis()
                val elapsed = now - lastHomeTimestamp
                lastHomeTimestamp = now

                if (elapsed <= DOUBLE_CLICK_THRESHOLD_MS) {
                    // ── Double click detected ────────
                    handler.removeCallbacksAndMessages(null) // Cancel the delayed backup launcher
                    Log.d(TAG, "Double HOME press → opening Yandex launcher")
                    openYandexLauncher()
                } else {
                    // ── Single click (Instant) ────────
                    Log.d(TAG, "Single HOME press → returning to pajvelTV immediately")
                    returnToLauncher()
                    
                    // Агрессивно запускаем еще раз через 400мс!
                    // Если Google/Системный Launcher всё же прорвется, мы вылезем поверх него.
                    handler.postDelayed({ returnToLauncher() }, 400)
                }
            }
            // Catch both ACTION_DOWN and ACTION_UP for KEYCODE_HOME to prevent the OS 
            // from launching its default home app.
            return true
        }
        return super.onKeyEvent(event)
    }

    /** Bring our launcher to front */
    private fun returnToLauncher() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
    }

    /** Launch Yandex OS launcher by package name */
    private fun openYandexLauncher() {
        try {
            val intent = packageManager.getLaunchIntentForPackage(YANDEX_LAUNCHER_PACKAGE)
                ?: packageManager.getLeanbackLaunchIntentForPackage(YANDEX_LAUNCHER_PACKAGE)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
            } else {
                // Fallback: try explicit main activity
                val fallback = Intent(Intent.ACTION_MAIN).apply {
                    setPackage(YANDEX_LAUNCHER_PACKAGE)
                    addCategory(Intent.CATEGORY_HOME)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(fallback)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Could not open Yandex launcher: ${e.message}")
            // If Yandex launcher is not installed, just go back to our launcher
            returnToLauncher()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Required override — no-op; we only use key filtering
    }

    override fun onInterrupt() {
        Log.d(TAG, "LauncherService interrupted")
        pendingSingleClick?.let { handler.removeCallbacks(it) }
        pendingSingleClick = null
    }

    override fun onDestroy() {
        super.onDestroy()
        pendingSingleClick?.let { handler.removeCallbacks(it) }
        pendingSingleClick = null
    }
}
