#!/usr/bin/env bash
# Films the navigation animations of the installed build with real touch input.
set -ux
adb() { timeout 90 "$(type -P adb)" "$@"; }
P=com.alananasss.kittytune; A=$P/.MainActivity; OUT=$1; mkdir -p "$OUT"
alive() { adb shell true || { echo "EMULATOR GONE: $1"; exit 1; }; }
[ "$3" = skiavk ] && { adb root; sleep 3; adb wait-for-device; adb shell setprop debug.hwui.renderer skiavk; }
adb shell settings put global hide_error_dialogs 1
sleep 45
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
pref whats_new <<< '<?xml version="1.0" encoding="utf-8"?><map><string name="seen">2026-11-together</string></map>'
pref kitty_pet <<< '<?xml version="1.0" encoding="utf-8"?><map><boolean name="announced" value="true" /><boolean name="announce_eligible" value="false" /></map>'
adb shell wm size 540x1200; adb shell wm density 210; sleep 5
speed() { adb shell settings put global animator_duration_scale "$1"; }
open() { adb shell am start -n $A --es kittytune_opens "$1" >/dev/null; }
# Start afresh on Home, then open the given pages at normal speed.
prep() { speed 1; adb shell am force-stop $P; adb shell am start -W -n $A; sleep 9; alive home; shot home; for p in "$@"; do open "$p"; sleep 3; alive "$p"; done; }
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
# film <name> <scale> <commands on the device>
film() {
  if adb shell dumpsys window windows | grep -q 'Not Responding'; then echo "ERROR DIALOG: $1"; adb shell input tap 280 742; sleep 2; fi
  alive "$1"; speed "$2"; sleep 1; shot "$1-start"
  adb shell screenrecord --size 540x1200 --bit-rate 12000000 --time-limit 60 /sdcard/$1.mp4 & local r=$!
  sleep 2; adb shell "$3"; adb shell pkill -INT screenrecord; wait $r; sleep 1
  adb pull /sdcard/$1.mp4 "$OUT/$1.mp4"; shot "$1-end"
}
S=20
# Fast past the touch slop, then a slow drag: one real finger movement stretched 20 times.
# drag <y> <from x> <to x> <centiseconds>: the position follows the clock, whatever the frame rate.
drag='mv() { input motionevent $1 $2 $3; }
now() { read u _ </proc/uptime; u=${u%.*}${u#*.}; }
drag() { now; t0=$u; while now; t=$((u-t0)); [ $t -lt $4 ]; do mv MOVE $(($2+($3-$2)*t/$4)) $(($1+t/20)); done; mv MOVE $3 $(($1+$4/20)); }
start() { mv DOWN 1 $1; mv MOVE 12 $1; mv MOVE 28 $1; }
'
commit="$drag start 650; drag 650 30 320 900; mv UP 320 695; sleep 10"
cancel="$drag start 650; drag 650 30 300 900; sleep 4; drag 650 300 14 600; mv UP 14 680; sleep 7"
long="$drag start 650; drag 650 30 525 900; mv UP 525 695; sleep 10"
twice="$drag start 650; drag 650 30 320 700; mv UP 320 685; sleep 2; start 560; drag 560 30 320 900; mv UP 320 605; sleep 10"
for theme in yes no; do
  adb shell cmd uimode night $theme; T=$([ $theme = yes ] && echo dark || echo light)
  prep alarms;         film $T-open   $S "am start -n $A --es kittytune_opens history; sleep 12"
                       film $T-swipe  $S "$commit"
  prep alarms history; film $T-button $S "input keyevent 4; sleep 12"
  [ $theme = no ] && continue
  prep alarms history; film $T-cancel $S "$cancel"
  prep alarms history; film $T-long   $S "$long"
  prep alarms history; film $T-twice  $S "$twice"
done
speed 1; adb install -r -t apk/app-debug-androidTest.apk
adb shell am instrument -w -e class $P.ui.navigation.ClosingScreenKeepAliveDeviceTest $(adb shell pm list instrumentation | grep -o "$P[^ ]*/[^ ]*" | head -1) | tee "$OUT/devicetest.txt"
adb shell dumpsys window displays | grep -i roundedcorner | head -3 > "$OUT/corners.txt"
adb logcat -d -b crash > "$OUT/crash.txt"
ls -la "$OUT"
