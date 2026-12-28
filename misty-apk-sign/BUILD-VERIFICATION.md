# Build record — 18 December 2026

The two uploaded trees share Card.kt, Gate.kt, UsbCcid.kt, Apk.kt, CertQr.kt, Rust code, native binary and tests. MainActivity.kt differs only in the USB action and title. Misty adds the icon and updates identity and build files. Its own verification notes identify it as a rebrand of 0.3.3. Which APK ran on a handset is unknown.

Input SHA-256

    f6a51bebcd6a100fb94796bf55e186807246a06ba8620450c6a8057da628f6d4  FineIDProbe-0.3.3-source.zip
    ea03713bbcf3b7f27bb2fc143e0ec10edac7abb0b22cec6f6b30a7213e03dabc  MistyAPKSign-0.1.0-chip-source.zip

CLI build completed. The packaged manifest was inspected with aapt. The signed test artifact was created by Apk.kt using an ephemeral EC key in place of a physical card. Android Build Tools verified v2 and alignment. No private key is in this archive. Host test output follows. No Android installation, native rebuild, real attestation chain or smart card test was performed. APK ZIP timestamps can differ on rebuild.

    8 observed-layout counter cases passed
    8 status-only cases passed
    7 continuation cases passed
    8 retry/verification cases and 32 P-384 round trips including tamper checks passed
    Five QR binary round trips passed
    Generating 384 bit EC (secp384r1) key pair and self-signed certificate (SHA384withECDSA) with a validity of 2 days
    	for: CN=Disposable offline test
    9 synthetic attestation record cases passed
    SHA-256 and SHA3-384 matched JDK on empty input, abc and signed APK
    Verifies
    Verified using v1 scheme (JAR signing): false
    Verified using v2 scheme (APK Signature Scheme v2): true
    Verified using v3 scheme (APK Signature Scheme v3): false
    Verified using v3.1 scheme (APK Signature Scheme v3.1): false
    Verified using v4 scheme (APK Signature Scheme v4): false
    Verified for SourceStamp: false
    Number of signers: 1
    Alignment OK
