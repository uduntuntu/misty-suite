#!/bin/sh
# Alternative SDK/CLI build for Linux. Requires Kotlin CLI, SDK 35/build tools
# 35.0.0, JDK, zip and an already compiled arm64 Rust library.
set -eu
ROOT=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
: "${ANDROID_HOME:?Set ANDROID_HOME to the SDK path}"
: "${KOTLIN_HOME:?Set KOTLIN_HOME to the Kotlin 2.0.21 compiler directory}"
BT="$ANDROID_HOME/build-tools/35.0.0"
PLATFORM="$ANDROID_HOME/platforms/android-35/android.jar"
LIB="$ROOT/app/src/main/jniLibs/arm64-v8a/libfineid_probe.so"
[ -f "$LIB" ] || { echo 'Build the native library first: ./build-native.sh' >&2; exit 1; }
mkdir -p "$ROOT/build/manual" "$ROOT/dist"
B=$(mktemp -d "$ROOT/build/manual/apk.XXXXXXXX")
trap 'rm -rf "$B"' EXIT
mkdir -p "$B/dex" "$B/package/lib/arm64-v8a"
"$KOTLIN_HOME/bin/kotlinc" "$ROOT/app/src/main/java" -no-reflect -jvm-target 17 -classpath "$PLATFORM:$ROOT/app/libs/zxing-core-3.5.3.jar:$ROOT/app/libs/bcprov-jdk15to18-1.87.jar" -d "$B/classes.jar"
"$BT/d8" --lib "$PLATFORM" --min-api 26 --output "$B/dex" "$B/classes.jar" "$KOTLIN_HOME/lib/kotlin-stdlib.jar" "$ROOT/app/libs/"*.jar
sed 's/<manifest xmlns:/<manifest package="net.hopiavuori.mistyapksign" xmlns:/; s/<application android:label=/<application android:debuggable="false" android:extractNativeLibs="false" android:label=/' "$ROOT/app/src/main/AndroidManifest.xml" > "$B/AndroidManifest.xml"
"$BT/aapt2" compile --dir "$ROOT/app/src/main/res" -o "$B/resources.zip"
"$BT/aapt2" link "$B/resources.zip" -A "$ROOT/app/src/main/assets" -I "$PLATFORM" --manifest "$B/AndroidManifest.xml" --min-sdk-version 26 --target-sdk-version 35 --version-code 2 --version-name 1.0.1 -o "$B/base.apk"
cp "$B/dex"/classes*.dex "$B/package/"
cp "$LIB" "$B/package/lib/arm64-v8a/"
(cd "$B/package"; zip -q -0 -r "$B/base.apk" .)
"$BT/zipalign" -P 16 -f 4 "$B/base.apk" "$B/aligned.apk"
cp "$B/aligned.apk" "$ROOT/dist/MistyAPKSign-1.0.1-unsigned.apk"
"$BT/zipalign" -c -P 16 4 "$ROOT/dist/MistyAPKSign-1.0.1-unsigned.apk"
