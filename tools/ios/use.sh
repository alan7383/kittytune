#!/bin/sh
# Uses the app in the started simulator as a person would, and says when its screen stood still.
# Usage, on a Mac, after build-for-testing: tools/ios/use.sh FOLDER
set -u
app=com.alananasss.kittytune
mkdir -p "$1"; out=$(cd "$1" && pwd)
UDID=$(xcrun simctl list devices booted -j | python3 -c "import json,sys; print([d['udid'] for r in json.load(sys.stdin)['devices'].values() for d in r][0])")
run=$(ls build/xcode/Build/Products/*.xctestrun | head -1)
failed=0

try() {  # NAME: the test of that name, with what the app was doing every few seconds
  since=$(date '+%Y-%m-%d %H:%M:%S')
  (n=0; while sleep 6; do pid=$(pgrep -x KittyTune | head -1); n=$((n+1)); [ -n "$pid" ] && sample "$pid" 2 10 -mayDie -file "$out/$1-sample-$n.txt" > /dev/null 2>&1; done) & sampler=$!
  TEST_RUNNER_SHOTS="$out" xcodebuild test-without-building -xctestrun "$run" -destination "id=$UDID" -parallel-testing-enabled NO \
    -only-testing "KittyTuneUITests/$1" > "$out/$1.log" 2>&1 || { failed=1; grep -E 'error:|Failing|Not on screen' "$out/$1.log" | head -20; }
  kill $sampler
  xcrun simctl spawn "$UDID" log show --start "$since" --style compact --predicate 'process == "KittyTune"' > "$out/$1-app.txt" 2>&1
  echo "--- $1: times the screen stood still"; grep -o '[0-9:.]* .*main thread held.*' "$out/$1-app.txt" | cut -c1-200 | tail -60
}

xcrun simctl uninstall "$UDID" $app
xcrun simctl install "$UDID" build/xcode/Build/Products/Debug-iphonesimulator/KittyTune.app
try SignInTest
xcrun simctl terminate "$UDID" $app 2> /dev/null
data=$(xcrun simctl get_app_container "$UDID" $app data)/Library/Preferences
xcrun simctl spawn "$UDID" defaults write "$data/soundtune_auth" is_guest_mode -bool true
xcrun simctl spawn "$UDID" defaults write "$data/player_state" is_setup_completed -bool true
# A paired device that never answers, as when the other phone sleeps.
xcrun simctl spawn "$UDID" defaults write "$data/sync_state" known_devices -string \
  '[{"deviceId":"asleep","deviceName":"Asleep","host":"10.255.255.1","port":47653,"secret":"0123456789012345678901234567890123456789","platform":"android","lastSyncedAtMs":1,"pairedAtMs":1}]'
try PlayTest
exit $failed
