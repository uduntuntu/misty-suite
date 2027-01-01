# Misty-pw

Misty-pw generates passphrases in Finnish, English, Urdu and Gujarati on Linux
(x86-64 and ARM64) and Windows (x64, Windows 10 or later).

## Installation

Download the archive for your operating system and processor from
[GitHub Releases](https://github.com/uduntuntu/misty-pw/releases).
Extract the archive and open a terminal in the extracted directory.
Run `./misty-pw --help` on Linux or `.\misty-pw.exe --help` in PowerShell.

## Usage

Run `misty-pw` without arguments to generate one Finnish passphrase.
The examples below assume the executable is on your PATH.

```sh
misty-pw --language en --count 5
misty-pw --language ur Arab --verbose
misty-pw -l gu Gujr --simple
```

- `-l/--language <ISO-639-1> [<ISO-15924>]`: Finnish (`fi Latn`) by
  default; English (`en Latn`), Urdu (`ur Arab`) and Gujarati (`gu Gujr`)
  are available. The
  script is optional and both codes are case-insensitive. Unsupported
  pairs report that no wordlist is available; there is no fallback.
  The former `-e/--english` and `-u/--urdu` options are removed.
  CLI help and diagnostics remain English regardless of the selected language.
- `-s/--simple`: use a single ASCII space (U+0020) between words instead
  of randomly drawn separators. Quote the full phrase when passing it to
  a shell as one argument. This does not change the postfix.
- `-m/--max-length <u8>`: upper length limit, default 52. Default minimum is
  35. Below 35, the generator tries the requested length, reducing the word
  count or length only if necessary to find a valid phrase. A word and the
  postfix must fit.
- `-c/--count [<u8>]`: one by default, 35 without a value, or 1–100 with a
  value.
- `-v/--verbose`: report the strength summary on stderr.

Length means Unicode scalar values (`str::chars().count()`), including ASCII
separators and the three-character postfix. It is not UTF-8 byte length,
grapheme-cluster count or terminal column width. Urdu and Gujarati words have
no letter case. Text is emitted in logical Unicode order, without inserting any
directional formatting characters or reversing words. The terminal or text
editor is responsible for font shaping and bidirectional rendering; visual
ordering of mixed Urdu/ASCII characters can differ from stored order. Compare
the logical text, not its visual positions. Hand-typing support on named
Windows, Linux and Android input layouts requires separate device testing.

The generator uses three Finnish words, four to six English or Gujarati words,
or five to six Urdu words, subject to the length budget. The ordinary ASCII
inter-word alphabet excludes `&` and `;` (backslash was not in it). The
ordinary separator sets are:

| Profile | Inter-word separator characters |
| --- | --- |
| Finnish, English | `0123456789!#%/-.,:_*` |
| Urdu | `0123456789!#/-:_` |
| Gujarati | `0123456789-.,` |

Finnish and English
retain the original postfix (special character, then uppercase Latin letter
and digit in randomly selected order). Urdu and Gujarati use a fixed hyphen followed by
a random ASCII digit and a randomly selected native base letter. The GUI or
terminal font does not alter the logical password. Linux uses `/dev/random`; the
Windows build uses the native OS cryptographic RNG through `getrandom`. The
release binaries need no separately installed Rust runtime or wordlist, and
the Windows executable relies only on Windows system DLLs.

The Gujarati and Urdu ordinary separator and postfix sets are based on named
[Windows Gujarati](https://kbdlayout.info/KBDINGUJ/shiftstates) and
[Windows Urdu](https://kbdlayout.info/KBDURDU/shiftstates) keyboard mappings.
Those static tables cover all 64 Gujarati dictionary characters but only 46
of 47 Urdu dictionary characters (seven existing words contain U+0647).
Other layouts differ; for example, Linux Gujarati Inscript uses native
Gujarati digits on the normal number row. Physical manual entry and destination
input behavior have not been verified. See CONTRIBUTING.md for typing tests.

During generation, stdout contains only passphrases, one per line. A strength
summary is written to stderr when verbose or count is explicitly requested
(including count 1). Combining both options produces one summary. It is
emitted after successful generation and flushing stdout.

The summary reports the weakest nominal character-space estimate in the batch
and the worst-case recipe min-entropy. Character-space uses the actual
union of distinct characters in the selected dictionary, configured separators
and actual postfix components. A fixed space or hyphen contributes no random
choice to recipe strength. Character-space is a nominal uniform-character model, not the
actual strength of a passphrase. Recipe strength counts the ordered word
tuples that satisfy the length budget, the independently drawn inter-word
separators and the actual postfix probabilities, including the uniformly drawn
feasible word count. It assumes the attacker knows the selected dictionary,
language, length cap and algorithm, and that exact logical Unicode strings are
preserved by the password consumer. The figures do not model normalization,
transliteration, truncation or visual-confusable handling by another system.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) for development setup, build
instructions, testing and contribution guidelines.

## Licensing

The original Misty-pw source code is distributed under the [MIT
License](LICENSE).

Embedded dictionaries retain their respective licences. See [Wordlist
attribution](wordlists/ATTRIBUTION.md) for provenance, modifications and
redistribution conditions.

The commissioned avatar, application icon and associated visual branding are
excluded from the MIT License. No permission is granted to use these assets
in derivative products or to imply endorsement by Utu Hopiavuori.

## Acknowledgements

My sincere thanks to Hanna Sproul, who created my avatar during a
single Twitch stream on 29 January 2021. Her artwork has represented
me and my work ever since.
