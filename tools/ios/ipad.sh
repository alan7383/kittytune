#!/bin/sh
# Starts the app on a simulated iPad, as someone who skipped the account, and takes its main pages.
# Usage, on a Mac, after build-for-testing: tools/ios/ipad.sh FOLDER
set -eu
app=com.alananasss.kittytune; out=$1
xcrun simctl shutdown all || true  # one at a time: a runner has little memory
UDID=$(xcrun simctl list devices available -j | python3 -c "import json,sys; print([d['udid'] for r in json.load(sys.stdin)['devices'].values() for d in r if 'iPad' in d['name']][-1])")
xcrun simctl list devices | grep "$UDID"
xcrun simctl boot "$UDID" || true; xcrun simctl bootstatus "$UDID" -b > /dev/null
xcrun simctl install "$UDID" build/xcode/Build/Products/Debug-iphonesimulator/KittyTune.app
home=$(xcrun simctl get_app_container "$UDID" $app data); data=$home/Library/Preferences; mkdir -p "$data"
xcrun simctl spawn "$UDID" defaults write "$data/soundtune_auth" is_guest_mode -bool true
xcrun simctl spawn "$UDID" defaults write "$data/player_state" is_setup_completed -bool true
xcrun simctl spawn "$UDID" defaults write "$data/whats_new" seen -string "$(sed -n 's/.*EDITION = "\(.*\)".*/\1/p' app/src/main/java/com/alananasss/kittytune/ui/common/WhatsNew.kt)"
# The test installs the app once more: one that was never opened would lose what was just written for it.
xcrun simctl launch --stderr="$PWD/$out/ipad.err" "$UDID" $app -AppleLanguages "(en)"; sleep 25; xcrun simctl io "$UDID" screenshot "$out/ipad.png"; xcrun simctl terminate "$UDID" $app
since=$(date '+%Y-%m-%d %H:%M:%S')
run=$(ls build/xcode/Build/Products/*.xctestrun | head -1)
TEST_RUNNER_SHOTS="$(cd "$out" && pwd)" TEST_RUNNER_HOME_OF_APP="$home" xcodebuild test-without-building -xctestrun "$run" -destination "id=$UDID" -parallel-testing-enabled NO \
  -only-testing KittyTuneUITests/PadTest > "$out/PadTest.log" 2>&1 || {
  grep -E 'error:|Not on screen' "$out/PadTest.log" | head
  # What it left when it closed, which takes the system a moment to write.
  sleep 20
  find "$(dirname "$home")" -name '*crash*' -type f -exec cp {} "$out/" \; 2> /dev/null || true
  for report in "$HOME"/Library/Logs/DiagnosticReports/KittyTune*; do [ -f "$report" ] && cp "$report" "$out/"; done
  xcrun simctl spawn "$UDID" log show --start "$since" --style compact --predicate 'process == "KittyTune"' > "$out/PadTest-app.txt" 2>&1 || true
  grep -vE 'com.apple|KittyTune (costs|held)|D/Memory' "$out/PadTest-app.txt" | cut -c1-500 | tail -60
  python3 tools/ios/report.py "$out"/KittyTune*.ips || true
  exit 1
}
xcrun simctl shutdown "$UDID"
