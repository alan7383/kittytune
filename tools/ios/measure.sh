#!/bin/sh
# What the app costs once optimised, as people get it: processor time with a song, in front, with the player open and behind another app.
# Usage, on a Mac, after the Xcode project was made: tools/ios/measure.sh FOLDER
set -eu
app=com.alananasss.kittytune; mkdir -p "$1"; out=$(cd "$1" && pwd)
xcodebuild -project ios/app/KittyTune.xcodeproj -scheme KittyTune -configuration Release -sdk iphonesimulator \
  -derivedDataPath build/xcode ARCHS=arm64 ONLY_ACTIVE_ARCH=NO CODE_SIGN_IDENTITY=- build > "$out/build.log" 2>&1 || true
grep -E '^e: |^Inside: |error:|BUILD|Undefined symbol|^  "_' "$out/build.log" | head -40 || true
grep -q 'BUILD SUCCEEDED' "$out/build.log"
UDID=$(xcrun simctl list devices available -j | python3 -c "import json,sys; print([d['udid'] for r in json.load(sys.stdin)['devices'].values() for d in r if 'iPhone' in d['name']][-1])")
xcrun simctl boot "$UDID" || true; xcrun simctl bootstatus "$UDID" -b > /dev/null
xcrun simctl install "$UDID" build/xcode/Build/Products/Release-iphonesimulator/KittyTune.app
xcrun simctl launch "$UDID" $app > /dev/null; sleep 20; xcrun simctl terminate "$UDID" $app
home=$(xcrun simctl get_app_container "$UDID" $app data); data=$home/Library/Preferences
xcrun simctl spawn "$UDID" defaults write "$data/soundtune_auth" is_guest_mode -bool true
xcrun simctl spawn "$UDID" defaults write "$data/player_state" is_setup_completed -bool true
xcrun simctl spawn "$UDID" defaults write "$data/whats_new" seen -string "$(sed -n 's/.*EDITION = "\(.*\)".*/\1/p' app/src/main/java/com/alananasss/kittytune/ui/common/WhatsNew.kt)"
python3 - "$home/Documents/tone.wav" << 'PY'
import math, struct, sys, wave
w = wave.open(sys.argv[1], 'wb'); w.setnchannels(2); w.setsampwidth(2); w.setframerate(44100)
second = b''.join(struct.pack('<hh', v, v) for v in (int(3000 * math.sin(i * math.tau * 440 / 44100)) for i in range(44100)))
for _ in range(600): w.writeframes(second)  # longer than the whole measurement: this app has nothing else in its queue
w.close()
PY
spent() { ps -o cputime= -p "$pid" | awk -F: '{ s = 0; for (i = 1; i <= NF; i++) s = s * 60 + $i; print s }'; }
cost() {  # NAME SECONDS: the Mac sees the app as one of its own, so it also knows how often it wakes the processor and what energy that takes
  before=$(spent); top -l 2 -s "$2" -pid "$pid" -stats pid,cpu,idlew,power,mem,th > "$out/top.txt" 2>&1 & watching=$!
  nettop -P -x -L 2 -s "$2" -p "$pid" -J bytes_in,bytes_out > "$out/net.txt" 2>&1 & counting=$!
  sleep "$2"; after=$(spent); wait $watching $counting || true
  footprint "$pid" > "$out/footprint.txt" 2>&1 || true
  { echo "--- optimised, $1, over $2 s"
    echo "processor: $(awk -v a="$before" -v b="$after" -v s="$2" 'BEGIN { printf "%.1f", (b - a) / s * 100 }') % of one core"
    echo "memory: $(grep -m1 -oE 'Footprint: [0-9.]+ [KMG]B' "$out/footprint.txt")"
    echo "top (pid, % cpu, wakeups, energy, memory, threads): $(grep -E "^$pid" "$out/top.txt" | tail -1)"
    echo "network (bytes in, out): $(grep -F ".$pid," "$out/net.txt" | tr '\n' ' ')"; } | tee -a "$out/cost.txt"
}
# Nothing playing first: what is left then is the app alone.
pid=$(xcrun simctl launch "$UDID" $app -AppleLanguages "(en)" | grep -oE "[0-9]+$")
sleep 40; cost "nothing playing" 30; xcrun simctl terminate "$UDID" $app; sleep 2
pid=$(xcrun simctl launch --stderr="$out/measure.err" "$UDID" $app -AppleLanguages "(en)" -open "file://$home/Documents/tone.wav" | grep -oE "[0-9]+$")
sleep 60; cost "the app with a song" 40; xcrun simctl io "$UDID" screenshot "$out/song.png"
touch "$home/tmp/open-player"; sleep 20; cost "the player open" 40; xcrun simctl io "$UDID" screenshot "$out/player.png"
xcrun simctl launch "$UDID" com.apple.Preferences > /dev/null; sleep 10; cost "behind another app" 90; sample "$pid" 8 -file "$out/away-sample.txt" > /dev/null 2>&1 || true
grep -E 'plays [0-9]+ of' "$out/measure.err" | tail -15
[ "$(grep -cE 'plays [1-9][0-9]{3,} of' "$out/measure.err")" -ge 22 ] || { echo "error: it did not play all along, so these figures are not those of a song"; exit 1; }
