# Misty APK Sign

Misty APK Sign aims to let developers publish Android applications under a verified identity. APK signing is intended to use the signature certificate on a Finnish electronic identity card, validated against the certificate chain of the Digital and Population Data Services Agency (DVV).

The signed APK includes the cardholder's certificate so recipients can verify the signature and the signer's certified identity. DVV documents the contents of the [Citizen Certificate](https://dvv.fi/en/citizen-certificate-on-id-card).

The intended implementation uses Rust for the core logic and Kotlin only where Android integration requires it.

## Documentation

- [Development and testing](CONTRIBUTING.md)
- [Security considerations](SECURITY.md)
- [Build verification](BUILD-VERIFICATION.md)
- [Artwork and attribution](ARTWORK.md)
