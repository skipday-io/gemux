#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

if [ -d /usr/lib/jvm/java-21-openjdk-amd64 ]; then
  export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
fi
export PATH="$HOME/.local/bin:$PATH"

./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant io.skipday.tgui com.termux.permission.RUN_COMMAND || true
adb shell am start -n io.skipday.tgui/.TguiActivity
