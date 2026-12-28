# Development and testing

Version 1.0.0 was implemented by GPT-6, based on the MistyAPKSign 0.1.0 chip project. The implementation relies more heavily on Kotlin than intended.

Versions 1.0.0 and 1.0.1 use the card's authentication certificate (PIN1) when signing other APKs. The intended implementation uses the signature certificate (PIN2). Version 1.0.1 itself was signed externally using PIN2. Read [SECURITY.md](SECURITY.md) before testing.

## Build and installation

The application targets Android ARM64, with a minimum API level of 26 and target API level of 35. The full workflow requires a USB CCID reader, a supported card and an enrolled fingerprint. Version 1.0.1 has versionCode 2.

The Linux command-line build was tested with JDK 21, Kotlin 2.0.21, Android SDK Platform 35, Build Tools 35.0.0, NDK 27.3.13750724 and Rust 1.85.1.

Set `ANDROID_HOME` and `KOTLIN_HOME` to their installation directories. Install the Rust `aarch64-linux-android` target, then run:

```sh
export RUSTUP_TOOLCHAIN=1.85.1
./build-native.sh
./build-apk.sh
./test.sh
```

The native library is rebuilt from Rust. Exact byte equality with the historical 1.0.0 library was not established. The generated library is excluded from Git.

The APK build produces `dist/MistyAPKSign-1.0.1-unsigned.apk`. The test script runs the JVM tests and signs a temporary APK using a disposable key. Both the temporary key and signed copy are removed afterwards. The Gradle build route has not been tested.

For an isolated signing test, use a dedicated test keystore:

```sh
BT="$ANDROID_HOME/build-tools/35.0.0"
"$BT/apksigner" sign --ks /path/to/test.p12 --out test.apk dist/MistyAPKSign-1.0.1-unsigned.apk
"$BT/apksigner" verify --verbose --print-certs test.apk
"$BT/zipalign" -c -P 16 4 test.apk
```

Check the signature and generate the checksums of the actual signed file. Never commit signing keys or PINs.

## Test workflow

1. Select Read certificates. The application performs a local device integrity check before accessing USB. Unknown or rejected results block the read.
2. Select Show details, choose a certificate and approve with a fingerprint. The QR code contains the certificate in DER format; a suitable reader must support binary data.
3. Select Sign APK and choose an aligned unsigned APK. Approve the review with a fingerprint.
4. Check the file details and selected certificate. Cancel if anything differs from what you expect. The current implementation requests PIN1 for signing. Incorrect PIN entries consume retries.
5. Save the signed APK as a new document and verify the saved file independently.

## Components and artwork

ZXing Core 3.5.3 and Bouncy Castle 1.87 are included with license notices in `app/libs`. Rust dependencies are recorded in `rust/Cargo.lock`.

The project's own source code is licensed under the [MIT License](../LICENSE). Third-party components and artwork retain their own terms. See [ARTWORK.md](ARTWORK.md) for the commissioned artwork's attribution and license information.
