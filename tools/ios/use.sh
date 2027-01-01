#!/bin/sh
# Uses the app in the started simulator as a person would, and says when its screen stood still and why.
# Usage, on a Mac, after build-for-testing: tools/ios/use.sh FOLDER
set -u
app=com.alananasss.kittytune
mkdir -p "$1"; out=$(cd "$1" && pwd)
UDID=$(xcrun simctl list devices booted -j | python3 -c "import json,sys; print([d['udid'] for r in json.load(sys.stdin)['devices'].values() for d in r][0])")
run=$(ls build/xcode/Build/Products/*.xctestrun | head -1)
failed=0

report() {  # NAME LOG
  echo "--- $1: times the screen stood still"; grep -oE 'KittyTune (main thread held|held by) .*' "$2" | cut -c1-1500 | tail -80
  echo "--- $1: memory collections"; grep -oE 'collection [0-9]+: .*' "$2" | uniq | sed -n '1p;$p'
  echo "--- $1: what played"; grep -oE 'plays [0-9]+ of .*' "$2" | sed -n '1p;$p'
}
stalls() {  # NAME LOG FROM TO: how much of that time the screen stood still
  awk -v name="$1" -v a="$3" -v b="$4" '{ t = substr($2, 1, 8) } t >= a && t <= b && /main thread held/ { for (i = 1; i <= NF; i++) if ($i == "held") { n++; s += $(i + 1); if ($(i + 1) > m) m = $(i + 1) } }
    END { printf "--- %s, untouched from %s to %s: stood still %d times, %d ms in all, %d ms at most\n", name, a, b, n, s, m }' "$2"
}
cost() {  # NAME LOG FROM TO: what the app used meanwhile
  awk -v name="$1" -v a="$3" -v b="$4" '{ t = substr($2, 1, 8) } t >= a && t <= b && /KittyTune costs/ { for (i = 1; i <= NF; i++) if ($i == "costs") { n++; c += $(i + 1); m = $(i + 4); f += $(i + 6) } }
    END { if (n) printf "--- %s: %d %% of a processor, %d MB, %d frames a second\n", name, c / n, m, f / n; else printf "--- %s: nothing measured\n", name }' "$2"
}
must_play() {  # NAME LOG: at least five seconds went by in a song
  [ "$(grep -cE 'plays [1-9][0-9]{3,} of' "$2")" -ge 5 ] || { echo "error: $1 played nothing"; failed=1; }
}
try() {  # NAME: the test of that name
  since=$(date '+%Y-%m-%d %H:%M:%S')
  (while :; do echo "$(date '+%T') $(curl -m 10 -so /dev/null -w '%{http_code} %{time_total}' https://api-v2.soundcloud.com/)"; sleep 10; done > "$out/$1-network.txt" 2>&1) & probe=$!
  TEST_RUNNER_SHOTS="$out" xcodebuild test-without-building -xctestrun "$run" -destination "id=$UDID" -parallel-testing-enabled NO \
    -only-testing "KittyTuneUITests/$1" > "$out/$1.log" 2>&1 || { failed=1; grep -E 'error:|Failing|Not on screen' "$out/$1.log" | head -20; }
  kill $probe
  grep '^Taps' "$out/$1.log"
  xcrun simctl spawn "$UDID" log show --start "$since" --style compact --predicate 'process == "KittyTune"' > "$out/$1-app.txt" 2>&1
  echo "--- $1: the Mac's own network"; cat "$out/$1-network.txt"
  report "$1" "$out/$1-app.txt"
  # The simulator's own certificate service sometimes stops answering, and then no page of any app loads.
  if grep -q 'asked to evaluate TLS Trust' "$out/$1-app.txt" && ! grep -q 'TLS Trust result' "$out/$1-app.txt"; then echo "$1: the simulator checked no certificate at all: its fault, not the app's"; fi
}

xcrun simctl uninstall "$UDID" $app
xcrun simctl install "$UDID" build/xcode/Build/Products/Debug-iphonesimulator/KittyTune.app
try SignInTest
xcrun simctl terminate "$UDID" $app 2> /dev/null

home=$(xcrun simctl get_app_container "$UDID" $app data); data=$home/Library/Preferences
xcrun simctl spawn "$UDID" defaults write "$data/soundtune_auth" is_guest_mode -bool true
xcrun simctl spawn "$UDID" defaults write "$data/player_state" is_setup_completed -bool true
# A paired device that never answers, as when the other phone sleeps.
xcrun simctl spawn "$UDID" defaults write "$data/sync_state" known_devices -string \
  '[{"deviceId":"asleep","deviceName":"Asleep","host":"10.255.255.1","port":47653,"secret":"0123456789012345678901234567890123456789","platform":"android","lastSyncedAtMs":1,"pairedAtMs":1}]'
try PlayTest
must_play PlayTest "$out/PlayTest-app.txt"
[ -f "$out/PlayTest-quiet.txt" ] && stalls PlayTest "$out/PlayTest-app.txt" $(cat "$out/PlayTest-quiet.txt")
xcrun simctl terminate "$UDID" $app 2> /dev/null

# For a person to look at: what moves in the player shows only in a film.
xcrun simctl io "$UDID" recordVideo --codec h264 --force "$out/player.mp4" > /dev/null 2>&1 & film=$!
try LookTest
kill -INT $film; wait $film
xcrun simctl terminate "$UDID" $app 2> /dev/null

# A file, which plays without any network; a song from the network follows it.
home=$(xcrun simctl get_app_container "$UDID" $app data)  # installing the test again may have moved it
python3 - "$home/Documents/tone.wav" << 'PY'
import math, struct, sys, wave
w = wave.open(sys.argv[1], 'wb'); w.setnchannels(2); w.setsampwidth(2); w.setframerate(44100)
w.writeframes(b''.join(struct.pack('<hh', v, v) for v in (int(3000 * math.sin(i * 0.0627)) for i in range(44100 * 20)))); w.close()
PY
[ -f "$home/Documents/tone.wav" ] || { echo "error: no file to play"; exit 1; }
xcrun simctl launch --stdout="$out/file.out" --stderr="$out/file.err" "$UDID" $app -AppleLanguages "(en)" -open "file://$home/Documents/tone.wav" | tee "$out/pid.txt"
pid=$(grep -oE "[0-9]+$" "$out/pid.txt")
sleep 15; from=$(date '+%T'); sleep 15; xcrun simctl io "$UDID" screenshot "$out/file.png"; middle=$(date '+%T'); sleep 28; sample "$pid" 8 -file "$out/home-sample.txt" > /dev/null 2>&1; sleep 4; to=$(date '+%T')
xcrun simctl io "$UDID" screenshot "$out/file-next.png"
touch "$home/tmp/open-player"; sleep 5; open=$(date '+%T'); sleep 25; sample "$pid" 8 -file "$out/player-sample.txt" > /dev/null 2>&1; footprint "$pid" > "$out/footprint.txt" 2>&1; close=$(date '+%T'); xcrun simctl io "$UDID" screenshot "$out/file-player.png"
# Another app in front, as on a drive: the song goes on and the screen does not.
xcrun simctl launch "$UDID" com.apple.Preferences > /dev/null; sleep 8; footprint "$pid" > "$out/footprint-away.txt" 2>&1; away=$(date '+%T'); sleep 15; sample "$pid" 8 -file "$out/away-sample.txt" > /dev/null 2>&1; back=$(date '+%T')
xcrun simctl launch "$UDID" $app > /dev/null; sleep 3
touch "$home/tmp/dump-please"; for i in $(seq 40); do grep -q 'dumped: ' "$out/file.err" && break; sleep 1; done
python3 "$(dirname "$0")/memory.py" "$home/tmp/memory.dump" 2>&1 | tee "$out/memory.txt"
gzip -1 < "$home/tmp/memory.dump" > "$out/memory.dump.gz"; rm -f "$home/tmp/memory.dump"
report file "$out/file.err"
stalls "a file" "$out/file.err" "$from" "$middle"; stalls "the next song" "$out/file.err" "$middle" "$to"
stalls "the player open" "$out/file.err" "$open" "$close"
cost "the app with a song" "$out/file.err" "$middle" "$to"; cost "the player open" "$out/file.err" "$open" "$close"; cost "behind another app" "$out/file.err" "$away" "$back"
must_play file "$out/file.err"
grep 'Playback: plays' "$out/file.err" | grep -vq ': tone$' || { echo "error: no song from the network followed the file"; failed=1; }
analysed=$(grep -c 'Beat analysis starting' "$out/file.err")
[ "$analysed" -eq 0 ] || { echo "error: $analysed whole songs were fetched and analysed with every mix option off"; failed=1; }
exit $failed
