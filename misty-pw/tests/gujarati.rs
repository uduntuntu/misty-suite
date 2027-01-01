use std::collections::{BTreeMap, BTreeSet};
use std::process::Command;
const BIN: &str = env!("CARGO_BIN_EXE_misty-pw");
const WORDS: &str = include_str!("../wordlists/gu.txt");
const LETTERS: &str = "બહગદજડપરકતચટમનવલસય";
const SEP: &str = "0123456789-.,";

fn independently_count_recipe(cap: usize, separators: usize) -> f64 {
    let mut lengths = BTreeMap::new();
    for word in WORDS.lines() {
        *lengths.entry(word.chars().count()).or_insert(0u128) += 1;
    }
    let mut counts = BTreeMap::from([(0usize, 1u128)]);
    let mut feasible = Vec::new();
    for n in 1..=6 {
        let mut next = BTreeMap::new();
        for (total, count) in counts {
            for (&len, &multiplicity) in &lengths {
                if total + len <= cap {
                    *next.entry(total + len).or_insert(0u128) += count * multiplicity;
                }
            }
        }
        counts = next;
        if n >= 4 {
            let tuples: u128 = counts
                .iter()
                .filter(|&(&length, _)| (35..=cap).contains(&(length + n + 2)))
                .map(|(_, v)| v)
                .sum();
            if tuples > 0 {
                feasible.push((tuples as f64).log2() + (n - 1) as f64 * (separators as f64).log2());
            }
        }
    }
    (feasible.len() as f64).log2()
        + feasible.into_iter().fold(f64::INFINITY, f64::min)
        + ((10 * LETTERS.chars().count()) as f64).log2()
}

fn check(args: &[&str], cap: usize, count: usize, simple: bool, report: bool) {
    let result = Command::new(BIN).args(args).output().unwrap();
    assert!(result.status.success());
    let stdout = std::str::from_utf8(&result.stdout).unwrap();
    assert!(stdout.ends_with('\n'));
    assert_eq!(stdout.lines().count(), count);
    let dictionary: BTreeSet<_> = WORDS.lines().collect();
    let separators = if simple { " " } else { SEP };
    let mut nominal: BTreeSet<_> = WORDS.chars().filter(|&c| c != '\n').collect();
    nominal.extend(separators.chars());
    nominal.extend("-0123456789".chars());
    nominal.extend(LETTERS.chars());
    let mut shortest = usize::MAX;
    for phrase in stdout.lines() {
        let chars: Vec<_> = phrase.chars().collect();
        assert!((35..=cap).contains(&chars.len()));
        shortest = shortest.min(chars.len());
        let suffix = &chars[chars.len() - 3..];
        assert_eq!(suffix[0], '-');
        assert!(suffix[1].is_ascii_digit());
        assert!(LETTERS.contains(suffix[2]));
        let stem: String = chars[..chars.len() - 3].iter().collect();
        let words: Vec<_> = stem.split(|c| separators.contains(c)).collect();
        assert!((4..=6).contains(&words.len()));
        assert!(words.iter().all(|w| dictionary.contains(w)));
    }
    if report {
        let nominal_bits = (shortest as f64 * (nominal.len() as f64).log2()).floor();
        let recipe_bits = independently_count_recipe(cap, separators.chars().count()).floor();
        assert_eq!(
            std::str::from_utf8(&result.stderr).unwrap(),
            format!(
                "Strength (minimum per passphrase): character-space {nominal_bits:.0} bits; recipe-aware {recipe_bits:.0} bits\n"
            )
        );
    } else {
        assert!(result.stderr.is_empty());
    }
}
#[test]
fn gujarati_cli_profiles_and_separator_modes() {
    check(&["-l", "gu"], 52, 1, false, false);
    check(
        &["--language=GU", "gUjR", "--count=35"],
        52,
        35,
        false,
        true,
    );
    check(
        &["-l", "gu", "Gujr", "-s", "-m", "35", "-c", "8"],
        35,
        8,
        true,
        true,
    );
    check(&["-l", "GU", "--simple", "-c", "8"], 52, 8, true, true);
}
