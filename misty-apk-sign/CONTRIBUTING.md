# Development and testing

Version 1.0.0 was implemented by GPT-6, based on the supplied MistyAPKSign 0.1.0 chip project. The historical implementation relies more heavily on Kotlin than intended. Read [SECURITY.md](SECURITY.md) before testing.

Version 1.0.0 uses the card's authentication certificate (PIN1) for APK signing. The intended implementation uses the signature certificate (PIN2). The build and tests below document version 1.0.0, not the intended implementation.

The APK signature includes the certificate used for signing. See [SECURITY.md](SECURITY.md#certificate-data-and-publication) for the certificate's contents and the distinction between certificate data and private signing credentials.

## Build and installation

Android arm64-v8a, minimum API 26, target and compile API 35. USB Host, a compatible CCID reader, supported card and enrolled fingerprint are required for the full flow. The Android application ID and Gradle namespace are net.hopiavuori.mistyapksign. Internal packages retain fineidprobe for JNI compatibility. Version code 1 was requested and also occurs in the older prototype. A different signing certificate prevents in-place updates. Use a dedicated test device.

Linux CLI build tested with JDK 21, Kotlin compiler 2.0.21, Android SDK Platform 35, Build Tools 35.0.0, Bash and zip. Set ANDROID_HOME and KOTLIN_HOME to absolute directories. The latter must contain bin/kotlinc. From this directory run

    ./build-apk.sh
    ./test.sh

The first command produces dist/MistyAPKSign-1.0.0-unsigned.apk. The second runs JVM tests and signs a temporary copy with a throwaway key. It deletes the key and copy on exit. Never use a real key for this test. Gradle wrapper files are included as an alternative for development. The Gradle route was not tested.

For a native rebuild, install the Android NDK 27.3.13750724 and Rust, run rustup target add aarch64-linux-android and then ./build-native.sh before building the APK. The original build used the unchanged arm64 library from both input archives. A rebuild from Rust and binary equivalence remain unverified. The inherited .gitignore excludes jniLibs, so a fresh Git clone may require this step.

The unsigned file needs signing before installation. Use an existing trusted signer. For an isolated software-key trial, use a dedicated test keystore with Android Build Tools. Never commit keystores or PINs.

    BT="$ANDROID_HOME/build-tools/35.0.0"
    "$BT/apksigner" sign --ks /path/to/test.p12 --out test.apk dist/MistyAPKSign-1.0.0-unsigned.apk
    "$BT/apksigner" verify --verbose --print-certs test.apk
    "$BT/zipalign" -c -P 16 4 test.apk

For APKs signed by the app, repeat the last two checks on the actual saved file. Generate published checksums only after signing. Compare with sha256sum and openssl dgst -sha3-384.

## Test workflow

1. Tap Read certificates. A local hardware attestation runs before USB access. Unknown or rejected results block the read. USB permission may be requested separately.
2. Select Show details, choose a role and approve with a fingerprint. Tap the QR to enlarge it. The payload is raw DER. A reader must expose binary segments. At more than 2953 bytes the QR may be unavailable.
3. Choose Sign APK, approve the file picker, and select an aligned unsigned APK through Android's document picker. A second fingerprint approval binds the review to the private snapshot and signer.
4. Check the filename, size, unsigned digest and certificate subject. Cancel on any discrepancy. PIN1 followed by Authorise signing immediately requests the signature. A wrong PIN consumes a retry. There is no automatic resubmission.
5. Save to a new document. After readback, copy or export the SHA-256 and SHA3-384 checksums separately. The certificate fingerprint identifies the key certificate independently of APK bytes.

## Components and artwork

ZXing Core 3.5.3 and Bouncy Castle bcprov-jdk15to18 1.87 are included with notices in app/libs. See rust/Cargo.lock for Rust dependencies. See [ARTWORK.md](ARTWORK.md) for the commissioned artwork's attribution and terms. The project's own source code is licensed under the [MIT License](../LICENSE). Third-party components and artwork retain their respective terms.
