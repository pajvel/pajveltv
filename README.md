# PajvelTV — кастомный лаунчер Android TV

Системное Android-приложение, заменяющее стоковый лаунчер на TV-приставке. Регистрируется как HOME-активность через `LEANBACK_LAUNCHER` intent-filter, перехватывает системные кнопки и стартует с включения устройства.

## Стек
- **Kotlin** + **Jetpack Compose**
- **Compose for TV** (`androidx.tv:tv-foundation`, `tv-material` — alpha)
- **Leanback** для TV-фокус-навигации
- Android SDK 34, minSdk 21, Gradle 9.0

## Ключевые компоненты
- **`MainActivity.kt`** — основной Composable-UI лаунчера
- **`LauncherService.kt`** — `AccessibilityService` для перехвата системных кнопок (например, кнопки Home)
- **`BootReceiver.kt`** — авто-старт после включения устройства (`BOOT_COMPLETED`)

## Возможности
- Замена стокового домашнего экрана на TV-приставке
- **Turbo-кнопка**: `KILL_BACKGROUND_PROCESSES` чистит RAM от фоновых процессов одним кликом
- Список всех установленных приложений через `QUERY_ALL_PACKAGES`
- Авто-запуск после загрузки устройства
- Wi-Fi / VPN индикатор (`ACCESS_NETWORK_STATE`)

## Запуск
1. Открой проект в Android Studio
2. Подключи Android TV устройство или эмулятор (TV API 34+)
3. Run → Run 'app'

## Установка как лаунчер по умолчанию
После установки нажми кнопку HOME — система спросит, какой лаунчер использовать. Выбери `PajvelTV` и поставь галку «Всегда».

Чтобы перехват системных кнопок работал, дополнительно включи `LauncherService` в:
**Settings → Accessibility → PajvelTV**.
