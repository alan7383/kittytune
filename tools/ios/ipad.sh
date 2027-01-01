#!/bin/sh
# Starts the app on a simulated iPad, as someone who skipped the account, and takes its home and its player.
# Usage, on a Mac, after the app was built for the simulator: tools/ios/ipad.sh FOLDER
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
python3 - "$home/Documents/tone.wav" << 'PY'
import sys, wave
w = wave.open(sys.argv[1], 'wb'); w.setnchannels(2); w.setsampwidth(2); w.setframerate(44100); w.writeframes(bytes(44100 * 4 * 120)); w.close()
PY
xcrun simctl launch --stdout="$PWD/$out/ipad.out" --stderr="$PWD/$out/ipad.err" "$UDID" $app -AppleLanguages "(en)" -open "file://$home/Documents/tone.wav"
sleep 40; xcrun simctl io "$UDID" screenshot "$out/ipad.png"
touch "$home/tmp/open-player"; sleep 12; xcrun simctl io "$UDID" screenshot "$out/ipad-player.png"
xcrun simctl spawn "$UDID" launchctl list | grep -q $app || { echo "error: it closed on the iPad"; exit 1; }
xcrun simctl shutdown "$UDID"
