# Misty APK Sign 1.0.1

> [!CAUTION]
> Misty APK Sign still attempts to sign APKs with the card's authentication certificate (PIN1) instead of its signature certificate (PIN2). Do not use this proof of concept to sign production releases.

This release was rebuilt from the published source and signed externally by Utu Hopiavuori using his FinEID signature certificate (PIN2). The build and tests passed, and the signed APK was installed on his Android device.

## Upgrading from 1.0.0

The signing certificate has changed. Uninstall 1.0.0 before installing 1.0.1. Uninstalling removes the app's local data.

## Verification

Signing certificate SHA-256:

    8d6f562a3d38b2ccca6f0242cc397fc0d54d2f872233eac69cb971e1e43a0d04

Signed APK SHA-256:

    457bc51c7ddb86c29bdb08e5375de5594733da03df8a52b67f4a384065d0e132
