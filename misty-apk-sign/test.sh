#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
BT="${ANDROID_HOME:?}/build-tools/35.0.0"
DIR=app/src/main/java/net/hopiavuori/fineidprobe
APK=dist/MistyAPKSign-1.0.1-unsigned.apk
TMP=$(mktemp -d ./test.XXXXXXXX)
trap 'rm -rf "$TMP"' EXIT
LIBS=app/libs/bcprov-jdk15to18-1.87.jar:app/libs/zxing-core-3.5.3.jar
"$KOTLIN_HOME/bin/kotlinc" "$DIR"/{Card,CertQr,Apk,Integrity,Checksums}.kt *Test.kt -cp "$LIBS" -include-runtime -d "$TMP/tests.jar"
runTest() { java -cp "$TMP/tests.jar:$LIBS" "net.hopiavuori.fineidprobe.${1}Kt" "${@:2}"; }
runTest CardTest
runTest QrTest
keytool -genkeypair -keystore "$TMP/test.p12" -storetype PKCS12 -storepass android -alias test -keyalg EC -groupname secp384r1 -validity 2 -dname 'CN=Disposable offline test' -noprompt
runTest ApkTest "$TMP/test.p12" "$APK" "$TMP/signed.apk"
runTest PolicyTest "$TMP/signed.apk"
"$BT/apksigner" verify --verbose "$TMP/signed.apk"
"$BT/zipalign" -c -P 16 4 "$TMP/signed.apk"
echo "Alignment OK"
