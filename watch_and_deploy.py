import os
import sys
import time
import subprocess
from pathlib import Path

WATCH_DIR = Path(__file__).parent / "android" / "app" / "src" / "main"
GRADLEW = Path(__file__).parent / "android" / "gradlew.bat"

# Find ADB in Android SDK
ADB = "adb"
sdk_adb = Path(os.environ.get("LOCALAPPDATA", "")) / "Android" / "Sdk" / "platform-tools" / "adb.exe"
if sdk_adb.exists():
    ADB = str(sdk_adb)

def get_latest_mtime():
    max_mtime = 0
    for root, _, files in os.walk(WATCH_DIR):
        for f in files:
            if f.endswith((".kt", ".xml", ".kts")):
                try:
                    mt = os.path.getmtime(os.path.join(root, f))
                    if mt > max_mtime:
                        max_mtime = mt
                except OSError:
                    pass
    return max_mtime

def get_connected_devices():
    try:
        res = subprocess.run([ADB, "devices"], capture_output=True, text=True, shell=True)
        devices = []
        for line in res.stdout.strip().splitlines()[1:]:
            parts = line.strip().split()
            if len(parts) >= 2 and parts[1] == "device":
                devices.append(parts[0])
        return devices
    except Exception:
        return []

def check_devices():
    print(f"[*] ADB Path: {ADB}")
    devices = get_connected_devices()
    if devices:
        print(f"    Connected device(s): {', '.join(devices)}")
        return True
    else:
        print("    [!] No devices currently attached via ADB.")
        return False

def deploy():
    print("\n" + "=" * 60)
    print("  [⚡] Building APK (assembleDebug)...")
    print("=" * 60)
    
    cmd = [str(GRADLEW), "assembleDebug", "--stacktrace"]
    result = subprocess.run(cmd, cwd=str(GRADLEW.parent), shell=True)

    if result.returncode != 0:
        print(f"\n[X] Build failed with exit code {result.returncode}. Capturing compiler output...")
        diag = subprocess.run([str(GRADLEW), "compileDebugKotlin", "--stacktrace"], cwd=str(GRADLEW.parent), shell=True, capture_output=True, text=True)
        log_file = Path(__file__).parent / "build_error.log"
        log_file.write_text(diag.stdout + "\n" + diag.stderr, encoding="utf-8")
        print(diag.stdout)
        if diag.stderr:
            print(diag.stderr)
        return

    apk_path = Path(__file__).parent / "android" / "app" / "build" / "outputs" / "apk" / "debug" / "app-debug.apk"
    if not apk_path.exists():
        print(f"[X] APK not found at {apk_path}")
        return

    print("\n[✓] APK built successfully!")

    devices = get_connected_devices()
    if not devices:
        print("\n[!] No device connected via ADB.")
        print("    To install on your phone:")
        print("    1. Plug in via USB with USB Debugging enabled, OR")
        print("    2. Re-enable Wireless Debugging in Developer Options and run:")
        print("       adb connect <phone-ip>:<port>\n")
        return

    target = devices[0]
    print(f"[*] Installing {apk_path.name} to {target}...")
    install_res = subprocess.run([ADB, "-s", target, "install", "-r", "-d", str(apk_path)], shell=True)
    if install_res.returncode == 0:
        print("\n[✓] Install successful! Launching app on phone...")
        subprocess.run([ADB, "-s", target, "shell", "am", "start", "-n", "com.widjett.app/.MainActivity"], shell=True)
        print("[✓] Ready!\n")
    else:
        print(f"\n[X] ADB install failed with code {install_res.returncode}.")
        print("    If Wireless Debugging dropped, reconnect with: adb connect <phone-ip>:<port>\n")

def main():
    print(f"[*] Watching for Android changes in: {WATCH_DIR}")
    check_devices()
    print("[*] Running in background. It will auto-install on your phone whenever code changes are saved.\n")
    
    # Run initial deploy
    last_mtime = get_latest_mtime()
    deploy()
    
    while True:
        try:
            time.sleep(1.5)
            current_mtime = get_latest_mtime()
            if current_mtime > last_mtime:
                time.sleep(1.0)
                last_mtime = get_latest_mtime()
                deploy()
        except KeyboardInterrupt:
            print("\nStopped.")
            break

if __name__ == "__main__":
    main()
