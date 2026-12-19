#!/usr/bin/env bash
# Takes the Play Store screenshots on the emulator (NEVER on a real device: the tests wipe the app data).
# Usage: tools/store_screenshots.sh   → docs/store/screenshots/{de,en}/{phone,tablet}/*.png
# Phone: 1080×1920 (9:16). Tablet: 1600×2560 at 320 dpi (800 dp wide, tablet layout). Clean status bar (demo mode).
set -euo pipefail
cd "$(dirname "$0")/.."
export ANDROID_SERIAL=emulator-5554
ADB="${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools/adb"
adb() { "$ADB" -s "$ANDROID_SERIAL" "$@"; }
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]] || { echo "Nur auf dem Emulator ($ANDROID_SERIAL)." >&2; exit 1; }

demo() { adb shell am broadcast -a com.android.systemui.demo -e command "$@" >/dev/null; }
adb shell settings put global sysui_demo_allowed 1
demo enter
demo clock -e hhmm 0930
demo battery -e level 100 -e plugged false
demo network -e wifi show -e level 4 -e mobile hide
demo notifications -e visible false

restore() {
    demo exit || true
    adb shell wm size reset || true
    adb shell wm density reset || true
    adb shell cmd locale set-app-locales de.volab.app --locales "" || true
}
trap restore EXIT

./gradlew -q :app:installFullDebug :app:installFullDebugAndroidTest
for form in phone:1080x1920:420 tablet:1600x2560:320; do
    IFS=: read -r name size dpi <<<"$form"
    adb shell wm size "$size"
    adb shell wm density "$dpi"
    for lang in de en; do
        adb shell rm -rf /data/local/tmp/store
        adb shell am force-stop de.volab.app
        # The duel asks for this permission (Android 17); the system dialog would cover the screen.
        adb shell pm grant de.volab.app android.permission.ACCESS_LOCAL_NETWORK || true
        adb shell cmd locale set-app-locales de.volab.app --locales "$lang"
        sleep 2
        adb shell cmd locale get-app-locales de.volab.app
        adb shell am instrument -w -e class de.volab.app.ui.StoreScreenshots -e storeShots "$lang" -e storePrefix "$name" \
            de.volab.app.test/de.volab.app.HiltTestRunner | tail -2
        out="docs/store/screenshots/$lang/$name"
        rm -rf "$out"; mkdir -p "$out"
        adb pull /data/local/tmp/store/. "$out" >/dev/null
        rm -f "$out"/*fail_*.png
        ls "$out"
    done
done
adb shell rm -rf /data/local/tmp/store
