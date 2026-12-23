#!/bin/sh
# Fetches Google's TensorFlow Lite for iOS, the build its CocoaPod uses, into ios/app/Frameworks.
set -eu
cd "$(dirname "$0")/../../ios/app"
[ -d Frameworks/TensorFlowLiteC.xcframework ] && exit 0
mkdir -p Frameworks
curl -fsSL --retry 3 -o Frameworks/tflite.tgz https://dl.google.com/tflite-release/ios/prod/tensorflow/lite/release/ios/release/32/20240729-115310/TensorFlowLiteC/2.17.0/0c10b3543e01f547/TensorFlowLiteC-2.17.0.tar.gz
echo "9667b476015f136e5b332ce040e12822c4ac6d5c58947882ddc809cdff0fb99e  Frameworks/tflite.tgz" | shasum -a 256 -c -
tar -xzf Frameworks/tflite.tgz -C Frameworks --strip-components 2 TensorFlowLiteC-2.17.0/Frameworks/TensorFlowLiteC.xcframework
rm Frameworks/tflite.tgz
