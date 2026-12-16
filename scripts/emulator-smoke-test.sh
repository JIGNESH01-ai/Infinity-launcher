#!/bin/sh
# End-to-end smoke test for the Universal release APK on Android 9 x86_64.
# Run this file as a single command via android-emulator-runner: that action
# executes each non-comment line from its `script` input in a separate `sh`.
set -eu

PACKAGE='com.jigneshgaming.infinitylauncher'
WORKSPACE=${GITHUB_WORKSPACE:-$(pwd)}
EVIDENCE="$WORKSPACE/out/install-evidence"
APK="$WORKSPACE/out/Infinity-Launcher-Universal.apk"
mkdir -p "$EVIDENCE"
printf 'pwd=%s\nworkspace=%s\nshell=%s\n' "$(pwd)" "$WORKSPACE" "$(readlink /proc/$$/exe 2>/dev/null || echo unknown)" > "$EVIDENCE/environment.txt"

on_exit() {
    result=$?
    trap - 0
    adb logcat -d -v threadtime > "$EVIDENCE/logcat.txt" 2>&1 || true
    adb shell dumpsys package "$PACKAGE" > "$EVIDENCE/package.txt" 2>&1 || true
    adb shell dumpsys activity activities > "$EVIDENCE/activity-state.txt" 2>&1 || true
    exit "$result"
}
trap on_exit 0

run() {
    label="$1"
    shift
    printf '\n--- %s ---\n' "$label" >> "$EVIDENCE/smoke.log"
    printf '$ %s\n' "$*" >> "$EVIDENCE/smoke.log"
    if "$@" > "$EVIDENCE/last-command.log" 2>&1; then
        cat "$EVIDENCE/last-command.log" >> "$EVIDENCE/smoke.log"
    else
        result=$?
        cat "$EVIDENCE/last-command.log" >> "$EVIDENCE/smoke.log"
        summary=$(tail -n 8 "$EVIDENCE/last-command.log" | tr '\n' ' ')
        echo "::error::${label} failed (exit ${result}): ${summary}"
        return "$result"
    fi
}

run 'Emulator ABI' adb shell getprop ro.product.cpu.abi
if ! grep -F 'x86_64' "$EVIDENCE/last-command.log" > /dev/null; then
    echo '::error::Smoke test requires the configured x86_64 Android emulator.'
    exit 1
fi
run 'Install Universal APK' adb install -r "$APK"
run 'Installed package path' adb shell pm path "$PACKAGE"
run 'Grant Android 9 read permission' adb shell pm grant "$PACKAGE" android.permission.READ_EXTERNAL_STORAGE
run 'Grant Android 9 write permission' adb shell pm grant "$PACKAGE" android.permission.WRITE_EXTERNAL_STORAGE
run 'Start launcher entry activity' adb shell am start -W -n "$PACKAGE/net.kdt.pojavlaunch.TestStorageActivity"

# Application startup installs the bundled Java 8 runtime asynchronously.
# Require the Android x86_64 runtime to extract and prepare before considering
# this install smoke test successful.
sleep 20
attempt=0
while [ "$attempt" -lt 24 ]; do
    adb logcat -d -v brief > "$EVIDENCE/current-logcat.txt" 2>&1 || true
    if grep -F 'Bundled Java 8 runtime installed successfully.' "$EVIDENCE/current-logcat.txt" > /dev/null; then
        break
    fi
    if grep -F 'Internal JRE unpack failed' "$EVIDENCE/current-logcat.txt" > /dev/null; then
        echo '::error::Bundled Java 8 runtime installation failed on the emulator.'
        exit 1
    fi
    attempt=$((attempt + 1))
    sleep 5
done
adb logcat -d -v brief > "$EVIDENCE/current-logcat.txt" 2>&1 || true
if ! grep -F 'Bundled Java 8 runtime installed successfully.' "$EVIDENCE/current-logcat.txt" > /dev/null; then
    echo '::error::Bundled Java 8 runtime installation did not complete within two minutes.'
    exit 1
fi

run 'Launcher process remains alive' adb shell pidof "$PACKAGE:launcher"
run 'Capture resumed activity' adb shell dumpsys activity activities
cp "$EVIDENCE/last-command.log" "$EVIDENCE/activity-state.txt"
if grep -E 'ResumedActivity|mResumedActivity' "$EVIDENCE/activity-state.txt" | grep -F "$PACKAGE/net.kdt.pojavlaunch.LauncherActivity" > /dev/null; then
    echo 'LauncherActivity is resumed.' >> "$EVIDENCE/smoke.log"
else
    echo '::error::LauncherActivity was not resumed after startup. Inspect install-evidence logs.'
    exit 1
fi
