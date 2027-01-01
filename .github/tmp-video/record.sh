#!/usr/bin/env bash
# Films the navigation animations of the installed build with real touch input.
set -ux
adb() { timeout 90 "$(type -P adb)" "$@"; }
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
  alive "$1"; speed "$2"; sleep 1; shot "$1-start"
  adb shell screenrecord --size 540x1200 --bit-rate 12000000 --time-limit 60 /sdcard/$1.mp4 & local r=$!
  sleep 2; adb shell "$3"; adb shell pkill -INT screenrecord; wait $r; sleep 1
  adb pull /sdcard/$1.mp4 "$OUT/$1.mp4"; shot "$1-end"
}
S=20
# Fast past the touch slop, then a slow drag: one real finger movement stretched 20 times.
drag='mv() { input motionevent $1 $2 $3; }; go() { mv DOWN 1 $1; mv MOVE 12 $1; mv MOVE 26 $1; x=30; while [ $x -lt $2 ]; do mv MOVE $x $(($1+x/8)); x=$((x+4)); sleep 0.06; done; }; '
commit="$drag go 650 320; mv UP 320 690; sleep 10"
cancel="$drag go 650 300; sleep 3; x=296; while [ \$x -gt 20 ]; do mv MOVE \$x 687; x=\$((x-6)); sleep 0.05; done; mv UP 14 687; sleep 7"
twice="$drag go 650 320; mv UP 320 690; sleep 2; go 560 320; mv UP 320 600; sleep 10"
for theme in yes no; do
  adb shell cmd uimode night $theme; T=$([ $theme = yes ] && echo dark || echo light)
  prep alarms;         film $T-open   $S "am start -n $A --es kittytune_opens history; sleep 12"
                       film $T-swipe  $S "$commit"
  prep alarms history; film $T-button $S "input keyevent 4; sleep 12"
  [ $theme = no ] && continue
  prep alarms history; film $T-cancel $S "$cancel"
  prep alarms history; film $T-twice  $S "$twice"
done
adb shell dumpsys window displays | grep -i roundedcorner | head -3 > "$OUT/corners.txt"
adb logcat -d -b crash > "$OUT/crash.txt"
ls -la "$OUT"
