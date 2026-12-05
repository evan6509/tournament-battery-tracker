#!/usr/bin/env bash
set -euo pipefail
: "${RUNNER_TEMP:?}"
root="$RUNNER_TEMP/tournament-android-sdk"
mkdir -p "$root"
curl -fsSL --retry 2 https://dl.google.com/android/repository/platform-35_r02.zip -o "$root/platform.zip"
curl -fsSL --retry 2 https://dl.google.com/android/repository/build-tools_r35_linux.zip -o "$root/tools.zip"
unzip -q -o "$root/platform.zip" -d "$root/platform"
unzip -q -o "$root/tools.zip" -d "$root/tools"
printf 'ANDROID_JAR=%s\nBUILD_TOOLS=%s\n' "$root/platform/android-35/android.jar" "$root/tools/android-15" >> "$GITHUB_ENV"
