# Misty-PW 1.0.2

This release adds Gujarati passphrases and language-specific input conventions. Finnish remains the default.

## Changes

- Added 29,999 native-script Gujarati word forms.
- Replaced `-e/--english` and `-u/--urdu` with
  `-l/--language <ISO-639-1> [<ISO-15924>]`.
  Supported profiles: `fi Latn`, `en Latn`, `ur Arab`, `gu Gujr`.
  Codes are case-insensitive; unsupported combinations are rejected.
- Added `-s/--simple` for space-separated words.
- Introduced language-specific separators. Finnish and English retain
  their original postfix; Urdu and Gujarati use a hyphen, an ASCII
  digit and a random native letter.
- Updated strength estimates to reflect the selected separator and
  postfix probabilities. Fixed separators contribute no randomness.
- All four embedded wordlists are verified against SHA3-512 digests
  at startup.

## Examples

    misty-pw -l en -c 5
    misty-pw -l ur Arab
    misty-pw -l gu Gujr -s

Replace `-e` and `-u` with `-l en` and `-l ur` in existing scripts.
Quote passphrases when passing them as a single shell argument.

## Gujarati wordlist and licence

The Gujarati wordlist is derived from the native-script lexical types
in the [Dakshina v1.0 dataset](https://github.com/google-research-datasets/dakshina)
(Roark et al., 2020; [paper](https://aclanthology.org/2020.lrec-1.294/)).
It contains filtered, deduplicated and sorted word forms, not a
manually reviewed lemma inventory.

The Gujarati wordlist is licensed under
[CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/).
The Rust source remains MIT-licensed. Other dictionaries retain their
respective licences. See `wordlists/ATTRIBUTION.md`,
`wordlists/derive-gu.py` and `WORDLISTS.sha3-512` for provenance,
reproduction and integrity verification.

## Verification

Linux AMD64 passed the locked build, formatting, Clippy and all 25 Cargo
tests. Independent CLI checks covered all four language profiles,
separator and postfix rules, error handling, wordlist membership,
length constraints and strength estimates.

Linux ARM64 and Windows AMD64 executables were successfully
cross-compiled. Runtime testing on those platforms and physical
keyboard-entry testing remain outstanding.

## AI attribution

Attribution: OpenAI Dot agent (model identifier unavailable to the agent).
