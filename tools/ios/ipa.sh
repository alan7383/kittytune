#!/bin/sh
# Builds kittytune-ios.ipa at the root of the repository, unsigned: AltStore or SideStore signs it on installing.
# Usage, on a Mac: tools/ios/ipa.sh VERSION BUILD_NUMBER
set -eu
cd "$(dirname "$0")/../.."
chmod +x gradlew
./gradlew :ios:androidStrings
sh tools/ios/tflite.sh
command -v xcodegen > /dev/null || brew install xcodegen
(cd ios/app && xcodegen)
xcodebuild -project ios/app/KittyTune.xcodeproj -scheme KittyTune -configuration Release -sdk iphoneos \
  -derivedDataPath build/xcode ARCHS=arm64 ONLY_ACTIVE_ARCH=NO CODE_SIGNING_ALLOWED=NO \
  MARKETING_VERSION="$1" CURRENT_PROJECT_VERSION="$2" build > ipa.log 2>&1 || true
grep -E '^e: |^Inside: |error:|BUILD|Undefined symbol|^  "_' ipa.log | head -60 || true
grep -q 'BUILD SUCCEEDED' ipa.log
# Whoever signs the app themselves has few identifiers to spend: always the same one, and no extension asking for another.
app=build/xcode/Build/Products/Release-iphoneos/KittyTune.app
id=$(/usr/libexec/PlistBuddy -c 'Print :CFBundleIdentifier' $app/Info.plist)
[ "$id" = com.alananasss.kittytune ] || { echo "error: the app identifies itself as $id"; exit 1; }
[ ! -e $app/PlugIns ] && [ ! -e $app/Extensions ] || { echo "error: the app holds an extension"; exit 1; }
rm -rf Payload kittytune-ios.ipa
mkdir Payload
cp -R $app Payload/
zip -qry kittytune-ios.ipa Payload
ls -lh kittytune-ios.ipa
