use sha3::{Digest, Sha3_512};
use std::collections::BTreeSet;

const FI_BYTES: &[u8] = include_bytes!("../wordlists/fi.txt");
const EN_BYTES: &[u8] = include_bytes!("../wordlists/en.txt");
const UR_BYTES: &[u8] = include_bytes!("../wordlists/ur.txt");
const GU_BYTES: &[u8] = include_bytes!("../wordlists/gu.txt");
pub const FI_HASH: &str = "bd06a8e95a9bab9f93b54a1188c5d071f70f4a2a9fedf2cf783926187ec6a072b66fc41f5a42ad864f13ce3f1140088cd0df922e024fa6721a329b6dc9618075";
pub const EN_HASH: &str = "252e8cb74e47673787f0e215f6787ec5d52b76cfa948043e967e48d5e3c6821e40183ef791d02ad12611413e2223a934aa2dad5ef3eeb5e84261aa593bb16835";

pub const UR_HASH: &str = "bc0a66a7979bf6a9d0e5b09c6bd106e046a1fc8192a4e0c885128e2ec0d17f5d08c5c9d04bd0c060c1d26701edecdb6f4dc482fd37f49325b5a23fca5eb93c2d";
pub const GU_HASH: &str = "18bf804c127b59ad1b11fcef41d07582730a8ba08273c091bc82008a11f986626b82a108abddae6783e806f6ba57af46d9e7faaef2453958c86f1f62f55ff86b";

#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum Language {
    Finnish,
    English,
    Urdu,
    Gujarati,
}

impl Language {
    pub fn from_codes(language: &str, script: Option<&str>) -> Result<Self, String> {
        if language.len() != 2 || !language.bytes().all(|b| b.is_ascii_alphabetic()) {
            return Err("language must be a two-letter ISO 639-1 code".into());
        }
        if script.is_some_and(|s| s.len() != 4 || !s.bytes().all(|b| b.is_ascii_alphabetic())) {
            return Err("script must be a four-letter ISO 15924 code".into());
        }
        let language = language.to_ascii_lowercase();
        let script = script.map(|s| {
            let mut s = s.to_ascii_lowercase();
            s[..1].make_ascii_uppercase();
            s
        });
        match (language.as_str(), script.as_deref()) {
            ("fi", None | Some("Latn")) => Ok(Self::Finnish),
            ("en", None | Some("Latn")) => Ok(Self::English),
            ("ur", None | Some("Arab")) => Ok(Self::Urdu),
            ("gu", None | Some("Gujr")) => Ok(Self::Gujarati),
            (_, script) => Err(format!(
                "No wordlist available for {}{}.",
                language,
                script.map_or_else(String::new, |s| format!("-{s}"))
            )),
        }
    }

    pub(crate) fn suffix_letters(self) -> Option<&'static str> {
        match self {
            Self::Finnish | Self::English => None,
            Self::Urdu => Some("قوعرتےیہپاسدفحجکلشطبنم"),
            Self::Gujarati => Some("બહગદજડપરકતચટમનવલસય"),
        }
    }

    fn gujarati_base_letter(c: char) -> bool {
        matches!(c, '\u{0a85}'..='\u{0a8d}' | '\u{0a8f}'..='\u{0a91}' |
            '\u{0a93}'..='\u{0aa8}' | '\u{0aaa}'..='\u{0ab0}' |
            '\u{0ab2}'..='\u{0ab3}' | '\u{0ab5}'..='\u{0ab9}' |
            '\u{0ae0}'..='\u{0ae1}' | '\u{0af9}')
    }

    pub fn is_word_letter(self, c: char) -> bool {
        match self {
            Self::Finnish | Self::English => c.is_ascii_lowercase(),
            // Base-script Urdu/Arabic letters only; no combining marks,
            // punctuation, digits, tatweel, joiners or bidi controls.
            Self::Urdu => matches!(c,
                '\u{0621}'..='\u{063a}' | '\u{0641}'..='\u{064a}' |
                '\u{0679}' | '\u{067e}' | '\u{0686}' | '\u{0688}' |
                '\u{0691}' | '\u{0698}' | '\u{06a9}' | '\u{06af}' |
                '\u{06ba}' | '\u{06be}' | '\u{06c1}'..='\u{06c3}' |
                '\u{06cc}' | '\u{06d2}' | '\u{06d3}'
            ),
            Self::Gujarati => {
                Self::gujarati_base_letter(c)
                    || matches!(c,
                '\u{0a81}'..='\u{0a83}' | '\u{0abc}' | '\u{0abe}'..='\u{0ac5}' |
                '\u{0ac7}'..='\u{0ac9}' | '\u{0acb}'..='\u{0acd}' | '\u{0ae2}'..='\u{0ae3}')
            }
        }
    }
}

pub struct Wordlist<'a> {
    pub(crate) buckets: Vec<Vec<&'a str>>,
    pub(crate) language: Language,
    alphabet: BTreeSet<char>,
}

impl<'a> Wordlist<'a> {
    pub fn verify(bytes: &'a [u8], expected: &str, language: Language) -> Result<Self, String> {
        if format!("{:x}", Sha3_512::digest(bytes)) != expected {
            return Err("SHA3-512 wordlist fingerprint mismatch".into());
        }
        let text = std::str::from_utf8(bytes).map_err(|_| "wordlist is not UTF-8")?;
        if !text.ends_with('\n') {
            return Err("wordlist lacks its final newline".into());
        }
        let mut buckets = vec![Vec::new(); 256];
        let mut previous = "";
        let mut alphabet = BTreeSet::new();
        // split_terminator checks the actual LF-only representation; lines()
        // would also silently accept CRLF.
        for word in text.split_terminator('\n') {
            let characters = word.chars().count();
            if characters == 0
                || characters > u8::MAX as usize
                || !word.chars().all(|c| language.is_word_letter(c))
                || (language == Language::Gujarati
                    && !word
                        .chars()
                        .next()
                        .is_some_and(Language::gujarati_base_letter))
                || word <= previous
            {
                return Err(
                    "wordlist must contain sorted unique words in the selected alphabet".into(),
                );
            }
            alphabet.extend(word.chars());
            buckets[characters].push(word);
            previous = word;
        }
        if previous.is_empty() {
            return Err("empty wordlist".into());
        }
        Ok(Self {
            buckets,
            language,
            alphabet,
        })
    }

    pub fn embedded(language: Language) -> Result<Wordlist<'static>, String> {
        // Check every embedded resource even if only one is selected.
        let fi = Wordlist::verify(FI_BYTES, FI_HASH, Language::Finnish)
            .map_err(|e| format!("Finnish: {e}"))?;
        let en = Wordlist::verify(EN_BYTES, EN_HASH, Language::English)
            .map_err(|e| format!("English: {e}"))?;
        let ur = Wordlist::verify(UR_BYTES, UR_HASH, Language::Urdu)
            .map_err(|e| format!("Urdu: {e}"))?;
        let gu = Wordlist::verify(GU_BYTES, GU_HASH, Language::Gujarati)
            .map_err(|e| format!("Gujarati: {e}"))?;
        match language {
            Language::Finnish => Ok(fi),
            Language::English => Ok(en),
            Language::Urdu => Ok(ur),
            Language::Gujarati => Ok(gu),
        }
    }

    pub fn alphabet_size(&self) -> usize {
        self.alphabet.len()
    }

    pub(crate) fn alphabet_chars(&self) -> impl Iterator<Item = char> + '_ {
        self.alphabet.iter().copied()
    }

    pub fn len(&self) -> usize {
        self.buckets.iter().map(Vec::len).sum()
    }

    pub fn is_empty(&self) -> bool {
        self.len() == 0
    }
}
