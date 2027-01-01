#!/usr/bin/env bash
# Films the navigation animations of the installed build with real touch input.
set -ux
adb() { timeout 60 "$(type -P adb)" "$@"; }
P=com.alananasss.kittytune; A=$P/.MainActivity; OUT=$1; mkdir -p "$OUT"
alive() { adb shell true || { echo "EMULATOR GONE: $1"; exit 1; }; }
[ "$3" = skiavk ] && { adb root; sleep 3; adb wait-for-device; adb shell setprop debug.hwui.renderer skiavk; }
adb install -r -g "$2"
adb shell cmd overlay enable-exclusive --category com.android.internal.emulation.pixel_6
adb shell cmd overlay enable-exclusive --category com.android.systemui.emulation.pixel_6
adb shell cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural
adb shell settings put secure navigation_mode 2
adb shell settings put system show_touches 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put global heads_up_notifications_enabled 0
adb shell cmd package compile -m speed -f $P
pref() { adb shell "run-as $P sh -c 'mkdir -p shared_prefs; cat > shared_prefs/$1.xml'"; }
adb shell am force-stop $P
pref soundtune_auth <<< '<?xml version="1.0" encoding="utf-8"?><map><boolean name="is_guest_mode" value="true" /></map>'
pref player_state <<< '<?xml version="1.0" encoding="utf-8"?><map><boolean name="is_setup_completed" value="true" /><boolean name="support_banner_dismissed" value="true" /></map>'
speed() { adb shell settings put global animator_duration_scale "$1"; }
open() { adb shell am start -n $A --es kittytune_opens "$1" >/dev/null; }
# Start afresh on Home, then open the given pages at normal speed.
prep() { speed 1; adb shell am force-stop $P; adb shell am start -W -n $A; sleep 9; alive home; shot home; for p in "$@"; do open "$p"; sleep 3; alive "$p"; done; }
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
# film <name> <scale> <commands on the device>
film() {
  alive "$1"; speed "$2"; sleep 1; shot "$1-start"
  adb shell screenrecord --size 720x1600 --bit-rate 14000000 --time-limit 25 /sdcard/$1.mp4 & local r=$!
  sleep 2; adb shell "$3"; adb shell pkill -INT screenrecord; wait $r; sleep 1
  adb pull /sdcard/$1.mp4 "$OUT/$1.mp4"; shot "$1-end"
}
hold='mv() { input motionevent $1 $2 $3; }; '
S=6
cancel="$hold mv DOWN 2 1300; for i in 40 90 150 210 280 350 420 480 520; do mv MOVE \$i 1380; done; sleep 1; for i in 470 400 330 260 190 120 60 20 3; do mv MOVE \$i 1380; done; mv UP 3 1380; sleep 3"
twice="input swipe 2 1300 620 1450 900; sleep 0.25; input swipe 2 1100 620 1250 1800; sleep 4"
for theme in yes no; do
  adb shell cmd uimode night $theme; T=$([ $theme = yes ] && echo dark || echo light)
  prep alarms;         film $T-open   $S "am start -n $A --es kittytune_opens history; sleep 4"
                       film $T-swipe  $S "input swipe 2 1300 640 1500 3000; sleep 4"
  prep alarms history; film $T-button $S "input keyevent 4; sleep 4"
  [ $theme = no ] && continue
  prep alarms history; film $T-cancel $S "$cancel"
  prep alarms history; film $T-twice  $S "$twice"
  prep alarms history; film $T-real   1  "input swipe 2 1300 640 1500 450; sleep 1.5; am start -n $A --es kittytune_opens history; sleep 1.5; input keyevent 4; sleep 1.5"
done
adb shell dumpsys window displays | grep -i roundedcorner | head -3 > "$OUT/corners.txt"
adb logcat -d -b crash > "$OUT/crash.txt"
ls -la "$OUT"
