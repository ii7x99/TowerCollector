#!/bin/bash
# Builds a debug APK of TowerCollector without a system-wide JDK or Android Studio.
# Everything it downloads goes into .buildtools/ next to this script (delete it to clean up).
# Result: TowerCollector-dev.apk in this folder.
set -euo pipefail

cd "$(dirname "$0")"
ROOT="$PWD"
TOOLS="$ROOT/.buildtools"
SDK="$TOOLS/android-sdk"
mkdir -p "$TOOLS" "$SDK"

case "$(uname -s)" in
  Darwin) OS=mac ;;
  Linux)  OS=linux ;;
  *) echo "Unsupported OS: $(uname -s)"; exit 1 ;;
esac
case "$(uname -m)" in
  arm64|aarch64) ARCH=aarch64 ;;
  x86_64|amd64)  ARCH=x64 ;;
  *) echo "Unsupported CPU: $(uname -m)"; exit 1 ;;
esac

# --- JDK 21 (portable, no installer) ---
if [ ! -d "$TOOLS/jdk" ]; then
  echo ">> Downloading JDK 21 ($OS/$ARCH)..."
  curl -fL --retry 3 -o "$TOOLS/jdk.tar.gz" \
    "https://api.adoptium.net/v3/binary/latest/21/ga/$OS/$ARCH/jdk/hotspot/normal/eclipse"
  mkdir -p "$TOOLS/jdk-tmp"
  tar -xzf "$TOOLS/jdk.tar.gz" -C "$TOOLS/jdk-tmp"
  mv "$TOOLS/jdk-tmp/"* "$TOOLS/jdk"
  rm -rf "$TOOLS/jdk-tmp" "$TOOLS/jdk.tar.gz"
fi
if [ -d "$TOOLS/jdk/Contents/Home" ]; then
  export JAVA_HOME="$TOOLS/jdk/Contents/Home"
else
  export JAVA_HOME="$TOOLS/jdk"
fi
export PATH="$JAVA_HOME/bin:$PATH"
java -version

# --- Android command-line tools ---
if [ ! -x "$SDK/cmdline-tools/latest/bin/sdkmanager" ]; then
  echo ">> Downloading Android command-line tools..."
  ZIP=$(curl -fsL "https://dl.google.com/android/repository/repository2-3.xml" \
        | grep -o "commandlinetools-$OS-[0-9]*_latest.zip" | sort -t- -k3 -n | tail -1 || true)
  ZIP=${ZIP:-commandlinetools-$OS-13114758_latest.zip}
  curl -fL --retry 3 -o "$TOOLS/cmdline-tools.zip" "https://dl.google.com/android/repository/$ZIP"
  rm -rf "$TOOLS/ct-tmp" && mkdir -p "$TOOLS/ct-tmp" "$SDK/cmdline-tools"
  unzip -q "$TOOLS/cmdline-tools.zip" -d "$TOOLS/ct-tmp"
  rm -rf "$SDK/cmdline-tools/latest"
  mv "$TOOLS/ct-tmp/cmdline-tools" "$SDK/cmdline-tools/latest"
  rm -rf "$TOOLS/ct-tmp" "$TOOLS/cmdline-tools.zip"
fi
export ANDROID_HOME="$SDK"
export ANDROID_SDK_ROOT="$SDK"

echo ">> Accepting Android SDK licenses..."
yes | "$SDK/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$SDK" --licenses >/dev/null || true
# adb, for installing straight to a USB-connected phone
"$SDK/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$SDK" "platform-tools" >/dev/null

echo "sdk.dir=$SDK" > "$ROOT/local.properties"

# --- Build (the Android Gradle plugin downloads the matching SDK platform and build-tools itself) ---
echo ">> Building debug APK (first run downloads Gradle and dependencies, may take 5-15 minutes)..."
chmod +x ./gradlew
./gradlew --no-daemon --no-configuration-cache :app:assembleDevelopFdroidDebug

APK=$(ls -t app/build/outputs/apk/developFdroid/debug/*.apk | head -1)
cp "$APK" "$ROOT/TowerCollector-dev.apk"
echo
echo ">> Done: $ROOT/TowerCollector-dev.apk"
echo "   Install on a USB-connected phone (USB debugging on):"
echo "   $SDK/platform-tools/adb install -r \"$ROOT/TowerCollector-dev.apk\""
