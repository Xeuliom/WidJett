# WidJett Project Progress

## Completed Features
- **Hub & Core**: 
  - Glassmorphic UI with customizable theme colors.
  - Edge snapping for draggable floating widgets.
  - Global custom font selection and Windows startup integration toggle.
- **System Monitor Widget**:
  - Live resource tracking (CPU, RAM, Disk).
  - Background polling thread to prevent UI freezing.
  - Multi-core CPU heatmap UI with dynamic update rates.
- **Clock & Calendar**: 
  - Live clock with date display.
  - Interactive monthly calendar with jump-to-date dialog and persistent daily event editing.
- **Timer & Alarm**: 
  - Countdown timer and smartphone-style multi-alarm system (repeating days, editing, toggles).
- **Todo & Notes**:
  - Persistent task list with priority features.
  - Smart Notes panel with live search and auto-saving features.
- **Clipboard & Utilities**: 
  - Multi-clipboard manager that tracks recent entries.
- **Prayer Times**: 
  - Aladhan API integration.
  - Next prayer countdown and thread-safe data fetching.
- **Android App & Sync Server**:
  - Mobile companion app built with Kotlin/Jetpack Compose.
  - QR Code pairing and two-way local sync server over LAN.
  - Background sync worker to keep widgets and mobile app in sync.

## Recent Changes
- Optimized `widjett.spec` for a smaller build size by excluding heavy and unused packages.
- Redesigned System Monitor widget using a modern aesthetic.
- Patched thread safety issues for fetching APIs.
