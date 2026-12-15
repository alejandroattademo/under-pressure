#!/usr/bin/env bash
# Instala el SDK de Android (si falta) y compila el APK firmado.
set -euo pipefail
export ANDROID_HOME=/home/claude/android-sdk
ROOT=/home/claude/UnderPressure
if [ ! -x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" ]; then
  mkdir -p "$ANDROID_HOME/cmdline-tools" /home/claude/dl
  XML=$(curl -fsSL https://dl.google.com/android/repository/repository2-3.xml)
  ZIP=$(echo "$XML" | grep -o 'commandlinetools-linux-[0-9]*_latest.zip' | sort -t- -k3 -n | tail -1)
  curl -fsSL -o /home/claude/dl/cmdline.zip "https://dl.google.com/android/repository/$ZIP"
  unzip -q -o /home/claude/dl/cmdline.zip -d "$ANDROID_HOME/cmdline-tools"
  mv "$ANDROID_HOME/cmdline-tools/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
fi
yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --licenses >/dev/null || true
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "platforms;android-36" "build-tools;35.0.0" >/dev/null
echo "sdk.dir=$ANDROID_HOME" > "$ROOT/local.properties"
cd "$ROOT"
gradle --no-daemon -q testReleaseUnitTest assembleRelease "$@"
