# Security review guide — 1.0.0 proof of concept

Version 1.0.0 is a proof of concept. Production readiness has not been established. Report reproducible observations with the device model, OS build, reader model and stage. Use synthetic data when the cardholder's identity is not relevant to the test. Keep private keys and PINs out of reports.

## Certificate data and publication

The purpose of Misty APK Sign is to make the publisher's certified identity verifiable. The APK signature includes the cardholder's certificate. Recipients can inspect it and verify the signature with its public key.

According to [DVV's Citizen Certificate documentation](https://dvv.fi/en/citizen-certificate-on-id-card), the certificate contains the holder's name, electronic unique identification number (SATU), email address if supplied, public keys, validity periods, issuing country and issuer information. It contains no personal identity code, date of birth or home address. SATU identifies the holder; it is not a secret or a credential for signing.

The certificate is intended to be available to parties verifying a signature. That is distinct from publishing all citizens' certificates in a directory: DVV's [Citizen Certificate disclosure statement, section 1.8](https://dvv.fi/documents/16079645/220291440/Varmennekuvaus%2BKansalaisvarmenne%2BeIDAS%2Bv.1.9.pdf/1ef3c0a0-e578-c304-61d7-d8e0713e3b8b?t=1789648745604&version=1.0#page=8) says that personal certificates are no longer published in the public directory.

The private signing key and PINs remain confidential. A published certificate does not allow anyone to sign in the holder's name. See also DVV's [Certificate Information System privacy statement](https://dvv.fi/en/-/varmennetietojarjestelman-tietosuojaseloste-1).

## Boundaries and gaps

| Boundary | In this build | Residual risk or intended work |
|---|---|---|
| Device before Read | Fresh 32-byte challenge, AndroidKeyStore P-256 key, PKIX to pinned root public keys, certificate validity, bundled blocked serials, hardware attestation and key security levels, hardware-enforced locked boot state | The verifier runs on the same handset. Runtime root, a modified client or relay can undermine it. Add independent verification, freshness enforcement for revocations, app identity binding and a defined patch policy before relying on this. |
| Boot policy | Accept Verified or SelfSigned with an allowlisted GrapheneOS boot key. Unlocked, Unverified or Failed gives “Compromised device”. Other errors block as unverified. | A Verified result alone does not establish Google Play certification. No Play Integrity call, no runtime root guarantee. Strict parsing can reject valid devices. The assessment runs per Read, without continuous monitoring. |
| Reader | USB permission checked through UsbManager. Native probe recognises two ATRs and two fixed certificate paths, 4331 and 5016/4332. | No general PKCS#15 discovery, NFC or seven-certificate inventory. Reader identity and USB transport are not authenticated. PIN1 crosses USB. |
| Privacy | Public summary omits subject, issuer and personal certificate fields. Fingerprint approval gates each details view. Secure windows, pause dismissal and 30-second timeout protect details. | Both certificates enter app memory on read. Reader name, ATR and retry status remain visible. A biometric identifies an enrolled user, not necessarily the cardholder. The QR code represents the complete DER certificate. |
| Input | Fingerprint before system picker and again for the selected snapshot. Private cache, duplicate-name and common existing-signature rejection, unsigned ZIP32 under 2 GiB. | ZIP checks cannot establish installability or code safety. Provider filenames are untrusted. Very large inputs may exhaust resources. Abrupt process termination may leave cache files. No detailed package/permission review. |
| Signing | Re-read and compare card certificate, check dates and PIN retry status, validate P-384 card response, output APK Signature Scheme v2 with ECDSA/SHA-512. | Uses the authentication key and PIN1 instead of the signature key and PIN2. DVV issuer-chain validation, certificate policy and revocation checks are not implemented. Device and reader handle PIN1. |
| Output | Compare streamed and reread SHA-256 and SHA3-384. Separate certificate SHA-256. Explicit copy and checksum export. | No independent APK verifier inside the app. A provider can change bytes later. Clipboard copies leave the app. Verify the final artifact externally. |
| Provenance | Manifest and UI identify the implementation. No Internet or broad storage permission, backup and debugging disabled in supplied APK. | Attribution is descriptive. Authenticity requires independent verification of the release signer. |

## Physical tests still required

- Compare stock locked Android and supported locked GrapheneOS with an untrusted boot key, an unlocked lab handset and unavailable attestation. Check for absence of USB permission prompts and card traffic on rejection.
- Check card removal and replacement between read and signing. Confirm failures stop before PIN submission. Use test cards or a simulator for retry boundaries. Never deliberately exhaust a real card.
- Cancel each fingerprint prompt, switch apps, rotate and lock the screen. Check for stale dialogs, screenshots, exposed subjects, QR timeouts and cache residues.
- Check each role independently. Compare decoded DER bytes with a trusted reader. Test several display sizes, font scaling and QR enlargement.
- Exercise cancelled document selection, read-only destinations, failed readback, already signed input and interrupted output. Verify the final APK with Android Build Tools, compare both digests, and confirm that its embedded certificate identifies the intended signer.

## Offline trust material

Retrieved 2026-12-18 via HTTPS. Files under app/src/main/assets are build-time snapshots. Refresh and review before another release. No automatic updates or signature verification of the GrapheneOS metadata feed are implemented.

- roots.pem contains the certificates returned by https://android.googleapis.com/attestation/root
- blocked.txt contains all entry serial numbers from https://android.googleapis.com/attestation/status normalised to lowercase hexadecimal.
- graphene.txt contains 25 Pixel verified boot keys from https://grapheneos.org/articles/attestation-compatibility-guide
- Android attestation guidance at https://developer.android.com/privacy-and-security/security-key-attestation
