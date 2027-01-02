#!/bin/bash
# What each version of the app costs on a started emulator: processor, pictures drawn, memory, and how many seconds the
# network was in use. Usage: tools/android/cost.sh FOLDER NAME=APK...   Each version is measured twice, in turn.
set -u
app=com.alananasss.kittytune; out=$1; shift; mkdir -p "$out"
song=https://soundcloud.com/deafkev/deaf-kev-invincible-ncs-release
say() { echo "$*" | tee -a "$out/cost.txt"; }
sh_() { adb shell "$@" < /dev/null | tr -d '\r'; }
ticks() { sh_ "cat /proc/$1/stat" | sed 's/.*) //' | awk '{ print $12 + $13 }'; }  # hundredths of a second
received() { sh_ "cat /proc/net/dev" | awk -F'[: ]+' '/wlan0|eth0|radio0/ { n += $3 == "" ? $4 : $3 } END { print n + 0 }'; }
shot() { adb exec-out screencap -p > "$out/$name-$round-$1.png"; }
cost() {  # PHASE SECONDS
  local pid screen a b before after quiet=0 busy=0 last now
  pid=$(sh_ pidof $app); screen=$(sh_ pidof surfaceflinger)
  [ -n "$pid" ] || { say "$name $round | $1 | the app is closed"; failed=1; return; }
  sh_ "dumpsys gfxinfo $app reset" > /dev/null; a=$(ticks "$pid"); b=$(ticks "$screen"); before=$(received); last=$before; local start=$(date +%s%N)
  for _ in $(seq $(($2 / 5))); do sleep 5; now=$(received); [ $((now - last)) -gt 20000 ] && busy=$((busy + 1)); last=$now; done
  after=$(ticks "$pid"); local ms=$((($(date +%s%N) - start) / 1000000)); [ -n "$after" ] || { say "$name $round | $1 | the app closed"; failed=1; return; }
  say "$name $round | $1 | app $(((after - a) * 10000 / ms / 10)).$((((after - a) * 10000 / ms) % 10)) % of a core | screen service $((($(ticks "$screen") - b) * 1000 / ms)) % | $(sh_ "dumpsys gfxinfo $app" | awk '/Total frames rendered/ { print $4; exit }') frames in $((ms / 1000)) s | $(sh_ "dumpsys meminfo $app" | awk '/TOTAL PSS/ { print int($3 / 1024); exit }') MB | network busy in $busy of $(($2 / 5)) spells, $(((last - before) / 1024)) KB"
}
center() {  # TEXT: the middle of the first thing on screen that says it
  sh_ "uiautomator dump /sdcard/ui.xml" > /dev/null; sh_ "cat /sdcard/ui.xml" > "$out/$name-$round-ui.xml"
  python3 - "$out/$name-$round-ui.xml" "$1" << 'PY'
import re, sys
for node in re.findall(r'<node [^>]*>', open(sys.argv[1]).read()):
    said = ' '.join(re.findall(r'(?:text|content-desc)="([^"]*)"', node)); box = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', node)
    if re.search(sys.argv[2], said, re.I) and 'EditText' not in node and box:
        a, b, c, d = map(int, box.groups()); print((a + c) // 2, (b + d) // 2); break
PY
}
prefs() {  # FILE LINE
  printf '<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>%s</map>\n' "$2" > "$out/prefs.xml"; adb push "$out/prefs.xml" "/data/data/$app/shared_prefs/$1.xml" > /dev/null
}
failed=0; adb root; adb wait-for-device; sh_ "svc power stayon true"; sh_ "settings put system screen_off_timeout 1800000"
for round in 1 2; do for given in "$@"; do
  name=${given%%=*}; adb uninstall $app > /dev/null 2>&1; adb install -g "${given#*=}" || exit 1
  adb shell am start -W -n $app/.MainActivity > /dev/null; sleep 15; sh_ "am force-stop $app"
  prefs soundtune_auth '<boolean name="is_guest_mode" value="true" />'; prefs player_state '<boolean name="is_setup_completed" value="true" />'
  prefs whats_new "<string name=\"seen\">$(sed -n 's/.*EDITION = "\(.*\)".*/\1/p' app/src/main/java/com/alananasss/kittytune/ui/common/WhatsNew.kt)</string>"
  uid=$(sh_ "stat -c %u /data/data/$app"); sh_ "chown -R $uid:$uid /data/data/$app/shared_prefs; chmod 660 /data/data/$app/shared_prefs/*; restorecon -R /data/data/$app"
  # As the phone does by itself the night after an installation.
  adb shell am start -W -n $app/.MainActivity > /dev/null; sleep 20; shot home; sh_ "am force-stop $app"; sh_ "cmd package compile -f -m speed-profile $app"
  starts=""; for _ in 1 2 3 4 5; do starts="$starts $(sh_ "am start -W -n $app/.MainActivity" | awk '/TotalTime/ { print $2 }')"; sleep 4; sh_ "am force-stop $app"; sleep 2; done
  say "$name $round | cold starts, ms:$starts"
  adb logcat -c; sh_ "am start -W -n $app/.MainActivity" > /dev/null; sleep 15; cost "home, nothing playing" 30
  sh_ "am start -n $app/.MainActivity -a android.intent.action.VIEW -d $song" > /dev/null; sleep 12; shot search
  for _ in 1 2 3 4; do at=$(center 'Invincible'); [ -n "$at" ] && break; sleep 8; done
  [ -n "$at" ] || { say "$name $round | the song was not found"; failed=1; shot lost; continue; }
  sh_ "input tap $at"; sleep 20; shot playing
  sh_ "dumpsys media_session" | grep -m1 -A12 "$app" | grep -E "state=" | head -1 | cut -c1-150 | tee -a "$out/cost.txt"
  cost "small player, playing" 40
  sh_ "input keyevent 127"; sleep 4; cost "small player, paused" 30; sh_ "input keyevent 126"; sleep 3
  read -r width height <<< "$(sh_ "wm size" | sed 's/.* //; s/x/ /')"
  sh_ "input tap $((width * 35 / 100)) $((height * ${MINI_AT:-83} / 100))"; sleep 12; shot player; cost "player open" 40
  sh_ "input keyevent 127"; sleep 4; cost "player open, paused" 30; sh_ "input keyevent 126"; sleep 2
  sh_ "input keyevent 3"; sleep 8; cost "behind the home screen, playing" 120
  sh_ "dumpsys media_session" | grep -m1 -A12 "$app" | grep -E "state=" | head -1 | cut -c1-150 | tee -a "$out/cost.txt"
  adb logcat -d > "$out/$name-$round-log.txt"; adb logcat -d -b crash | tail -60 > "$out/$name-$round-crash.txt"
done; done
exit $failed
