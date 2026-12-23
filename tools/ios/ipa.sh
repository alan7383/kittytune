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
grep -E '^e: |error:|BUILD|Undefined symbol|^  "_' ipa.log | head -60 || true
grep -q 'BUILD SUCCEEDED' ipa.log
rm -rf Payload kittytune-ios.ipa
mkdir Payload
cp -R build/xcode/Build/Products/Release-iphoneos/KittyTune.app Payload/
zip -qry kittytune-ios.ipa Payload
ls -lh kittytune-ios.ipa
