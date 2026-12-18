#!/usr/bin/env bash
# Ressourcenschonender lokaler Build (ohne Android Studio). Nutzt ~/Android/Sdk.
# Aufruf: ./build.sh [install]   (install = per adb aufs angeschlossene Handy)
set -e
cd "$(dirname "$0")"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
echo "sdk.dir=$ANDROID_HOME" > local.properties
GR=gradle; [ -x ./gradlew ] && GR=./gradlew
nice -n 10 $GR --no-daemon --max-workers=1 -Dorg.gradle.jvmargs="-Xmx1024m" assembleDebug
APK=app/build/outputs/apk/debug/app-debug.apk
echo "APK: $(pwd)/$APK"
if [ "$1" = install ]; then "$ANDROID_HOME/platform-tools/adb" install -r "$APK"; fi
