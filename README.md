<div align="center">

# 🪟 WidJett
### Floating Desktop Widgets & Mobile Companion Ecosystem

**A lightweight, always-on-desktop widget engine built with PyQt5 paired with a modern Android companion app.**  
Glassmorphic UI · Two-Way LAN Sync · Edge Snapping · Native System Integration

[![Python](https://img.shields.io/badge/Python-3.8%2B-3776AB?style=flat-square&logo=python&logoColor=white)](https://python.org)
[![PyQt5](https://img.shields.io/badge/PyQt5-5.15%2B-41CD52?style=flat-square&logo=qt&logoColor=white)](https://riverbankcomputing.com/software/pyqt/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0%2B-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Android-Jetpack%20Compose-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Platform](https://img.shields.io/badge/Platform-Windows%2010%2F11%20%7C%20Android-0078D4?style=flat-square&logo=windows&logoColor=white)](https://microsoft.com/windows)
[![License](https://img.shields.io/badge/License-MIT-purple?style=flat-square)](LICENSE)

</div>

---

## ✨ Desktop Widgets

| Widget | Description |
|---|---|
| 🕐 **Clock** | Digital clock with real-time seconds, date, and always-on-top mode. |
| 📅 **Calendar** | Monthly calendar grid, interactive jump-to-date picker, and daily event editor. |
| ⏱️ **Timer & Alarm** | Countdown timer + smartphone-grade multi-alarm system (repeating days, custom audio alerts). |
| ✅ **Todo** | Persistent task list with priority tags, inline edits, and instant autosave. |
| 📋 **Clipboard** | Multi-entry history monitor tracking your recent clipboard copies. |
| 📒 **Smart Notes** | Dedicated note-taking panel with instant search, tags, and debounced auto-saving. |
| 🕌 **Prayer Times** | Aladhan API integration with next-prayer countdown and custom city settings. |
| 💻 **System Monitor** | Live CPU core heatmap, circular progress donuts for RAM & Disk, and top process monitor. |
| 📑 **Daily Agenda** | Unified daily dashboard aggregating today's events, notes, pending todos, and prayer times. |
| 📁 **File Share** | Direct local file transfer hub between Windows desktop and Android devices over Wi-Fi. |

### 🎛️ Desktop Hub Capabilities
- 🎨 **Glassmorphism & Custom Themes**: Custom header and body RGBA tinting for all widgets.
- 🖋️ **Global Typography**: Choose any installed system font for unified rendering.
- 🧲 **Magnetic Edge Snapping**: Draggable widgets snap smoothly to monitor edges (12 px threshold).
- 📌 **Always On Top**: Individual pin controls per widget.
- 🚀 **Windows Startup Integration**: One-click toggle for running on system boot.
- 🔄 **In-App Auto-Update**: Checks GitHub releases for updates seamlessly in the background.

---

## 📱 Android Companion App

WidJett includes a companion Android app built with **Kotlin and Jetpack Compose** located in [`android/`](file:///c:/Users/viewsonic/Desktop/winapp/android).

- ⚡ **Seamless QR Pairing**: Pair phone and PC instantly by scanning a QR code from the Desktop Hub.
- 🔄 **Resilient Multi-Network LAN Sync**:
  - Automatically discovers the desktop via UDP discovery broadcasts.
  - Reconnects automatically even when switching between different Wi-Fi networks and subnets.
  - End-to-end token authenticated HTTP REST sync over local network.
- 📲 **Android Home Screen App Widgets**:
  - **Todo Widget**: View pending tasks and check items off directly from your Android home screen.
  - **Prayer Times Widget**: Live countdown to the next prayer.
  - **Sync Widget**: At-a-glance status of desktop connectivity with manual sync trigger.
- ⏰ **Background Alarm & Reminders**:
  - Foreground `TimerService` and Android `AlarmManager` with device reboot persistence (`BootReceiver`).
  - `DailyReminderWorker` for scheduled notifications.
- 📂 **Instant File Sharing**: Send and receive files between PC and Android without cloud storage or cables.

---

## 🛠️ Getting Started

### Prerequisites
- **Windows**: Windows 10 or 11, Python 3.8+
- **Android** (Optional): Android 8.0+ (API 26+) for the companion app

---

### 🖥️ Windows Desktop Setup

#### 1. Clone the repository
```bash
git clone https://github.com/Xeuliom/WidJett.git
cd WidJett
```

#### 2. Install dependencies
```bash
pip install -r requirements.txt
```

#### 3. Run WidJett
```bash
python main.py
```

#### 4. Build Standalone Windows Executable
```bash
python -m PyInstaller --clean widjett.spec
```
The compiled single-file binary will be located at `dist/widjett.exe`.

---

### 📱 Android Companion Setup

Ensure your Android device has **USB Debugging** enabled and is connected via USB or Wi-Fi adb.

#### Automated 1-Click Install
Run the provided batch or PowerShell script from the repository root:
```cmd
install_mobile.bat
```
*Or with PowerShell:*
```powershell
.\install_mobile.ps1
```

#### Developer Hot-Reload / Auto-Deploy
Watch Kotlin and Android resource files for changes and automatically rebuild/deploy to your device:
```bash
python watch_and_deploy.py
```

---

## 📁 Project Structure

```
WidJett/
├── main.py                   # Desktop application entry point & widget engine
├── sync_server.py            # Desktop LAN sync server (HTTP + UDP beacon)
├── widjett.spec              # PyInstaller build specification
├── requirements.txt          # Python package dependencies
├── version.json              # Version metadata for updater
│
├── widgets/                  # Modular desktop widgets
│   ├── sysmonitor.py         # Advanced system monitor (CPU heatmap, RAM, Disk)
│   └── smartnotes.py         # Smart Notes editor with debounce autosave
│
├── android/                  # Native Android Companion App (Jetpack Compose)
│   ├── app/src/main/
│   │   ├── java/com/widjett/app/
│   │   │   ├── MainActivity.kt           # Mobile UI entry & Jetpack Compose navigation
│   │   │   ├── MainViewModel.kt          # Shared state & live sync orchestration
│   │   │   ├── data/                     # SyncRepository, local models & storage
│   │   │   ├── alarm/                    # TimerService, AlarmReceiver, BootReceiver
│   │   │   ├── notifications/            # DailyReminderWorker
│   │   │   ├── ui/screens/               # Screens (Home, Todos, Notes, Calendar, Prayer, Hub)
│   │   │   └── widget/                   # Android App Widgets (Todo, Prayer, Sync)
│   │   ├── res/                          # Vector drawables, themes, and layouts
│   │   └── AndroidManifest.xml
│   ├── build.gradle.kts      # Android Gradle build scripts
│   └── settings.gradle.kts
│
├── install_mobile.bat        # Automated ADB build & install script
├── install_mobile.ps1        # PowerShell mobile installer
├── watch_and_deploy.py       # Live file watcher & auto-deploy daemon
└── logo.png                  # Application branding asset
```

---

## ⚙️ Data & Persistence

All desktop user data and configurations are saved locally in:

```
%APPDATA%\widjett\
├── data.json              # Widget positions, theme settings, font, todos, sync token
├── notes.json             # Smart Notes content
├── alarms.json            # Repeating alarm configurations
├── clipboard_history.json # Monitored clipboard entries
├── calendar_events.json   # Calendar daily events
├── prayer_settings.json   # Location & calculation methods
├── prayer_cache.json      # Cached prayer timings
├── pomodoro.json          # Pomodoro stats & session counts
└── tasks.txt              # System vacuum and logged tasks
```

---

## 🔑 Dependencies

| Component | Library | Purpose |
|---|---|---|
| **GUI** | `PyQt5` | Main window management, rendering, layouts |
| **Windows APIs** | `pywin32` | Clipboard monitoring, process management, registry startup |
| **Hotkeys** | `pynput` | Global hotkey hooks |
| **System Info** | `psutil` | CPU, RAM, Disk, and per-process usage statistics |
| **File Watcher** | `watchdog` | Live reload for notes and file modifications |
| **QR Pairing** | `qrcode[pil]` | Generates pairing QR codes directly in the Hub dialog |
| **Android App** | Jetpack Compose | Modern declarative mobile UI and Material 3 design |
| **Android Sync** | OkHttp & Coroutines | Resilient LAN communication and background jobs |

---

## 🔄 Changelog

### v1.4.0 — Android Companion App & Multi-Network Sync
- **📱 Android Companion App**:
  - Full native mobile companion written in Kotlin + Jetpack Compose.
  - Seamless two-way synchronization for Todos, Notes, Alarms, Calendar Events, and Prayer Times.
  - Android home screen app widgets (Todo Widget, Prayer Times Widget, Sync Status Widget).
  - Background `TimerService` and resilient `AlarmManager` with `BootReceiver` support.
- **🔄 Multi-Network Resilient LAN Sync**:
  - UDP discovery beacon & automatic IP resolution: devices discover and sync even across dual Wi-Fi networks and multi-homed subnets without requiring manual re-pairing.
  - Fast-ping latency debounce preventing connection status flickering.
  - Built-in zero-cloud LAN File Share between PC and Android.
- **📑 Daily Agenda Widget**:
  - Added new floating `Agenda` widget providing a consolidated view of today's schedule, active tasks, reminders, and notes.
- **🛡️ Repository Hardening**:
  - Comprehensive `.gitignore` configuration protecting sensitive runtime configs, 700MB+ crash dumps, and build caches.

### v1.3.0 — System Monitor Dashboard
- **💻 Modern System Monitor**: Compact circular progress donuts for CPU, RAM, and Disk space.
- **🔥 Core Heatmap**: Grid-based per-core CPU utilization canvas.
- **⚡ Background Polling**: Offloaded all metric collection to dedicated `QThread` to eliminate UI stutter.

### v1.2.0 — UI Fixes & Prayer Times Launch
- **🕌 Prayer Times**: Aladhan API integration with next-prayer countdown, threaded updates, and dedicated `LocationDialog`.
- **📅 Calendar**: Interactive month/year jump dialog and polished button interactions.
- **🧲 Edge Snapping**: Window dragging magnetically snaps to display edges.

---

## 📜 License

Distributed under the MIT License. See `LICENSE` for more information.
