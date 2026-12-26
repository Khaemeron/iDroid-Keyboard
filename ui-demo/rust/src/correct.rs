// SPDX-License-Identifier: Apache-2.0
//! Which dictionary candidate, if any, replaces the typed word.

use unicode_normalization::char::is_combining_mark;
use unicode_normalization::UnicodeNormalization;

/// Scores this high come from the dictionary's own whitelist of corrections.
pub const WHITELIST: f32 = 100.0;

pub struct Candidate {
    pub text: String,
    pub confidence: f32,
    pub known: bool,
}

fn lower(s: &str) -> Vec<char> {
    s.to_lowercase().chars().collect()
}

fn same(a: &str, b: &str) -> bool {
    lower(a) == lower(b)
}

fn fold(s: &str) -> String {
    s.to_lowercase()
        .nfd()
        .filter(|&c| !is_combining_mark(c))
        .collect()
}

/// True when two different words match once accents are removed.
pub fn accents_only(a: &str, b: &str) -> bool {
    !same(a, b) && fold(a) == fold(b)
}

/// "cant" and "can't": the same letters, only an apostrophe added.
pub fn apostrophe_only(typed: &str, candidate: &str) -> bool {
    let bare = candidate.replace(['\'', '\u{2019}'], "");
    bare != candidate && same(&bare, typed)
}

/// Same length with at most two letters different, as when two keys are just missed.
pub fn two_misses(a: &str, b: &str) -> bool {
    let (x, y) = (lower(a), lower(b));
    x.len() == y.len() && (1..=2).contains(&x.iter().zip(&y).filter(|(p, q)| p != q).count())
}

/// Edit distance of one, also accepting an adjacent transposition.
pub fn one_edit(a: &str, b: &str) -> bool {
    let (x, y) = (lower(a), lower(b));
    if x == y || x.len().abs_diff(y.len()) > 1 {
        return false;
    }
    if x.len() == y.len() {
        let differ: Vec<usize> = (0..x.len()).filter(|&i| x[i] != y[i]).collect();
        return match differ[..] {
            [_] => true,
            [i, j] => j == i + 1 && x[i] == y[j] && x[j] == y[i],
            _ => false,
        };
    }
    let (long, short) = if x.len() > y.len() {
        (&x, &y)
    } else {
        (&y, &x)
    };
    let (mut i, mut k, mut skips) = (0, 0, 0);
    while i < long.len() && k < short.len() {
        if long[i] == short[k] {
            k += 1;
        } else {
            skips += 1;
            if skips > 1 {
                return false;
            }
        }
        i += 1;
    }
    true
}

pub fn match_case(original: &str, replacement: &str) -> String {
    if original.chars().count() > 1 && original == original.to_uppercase() {
        return replacement.to_uppercase();
    }
    let mut rest = replacement.chars();
    match (original.chars().next(), rest.next()) {
        (Some(first), Some(head)) if first.is_uppercase() => {
            head.to_uppercase().chain(rest).collect()
        }
        _ => replacement.to_owned(),
    }
}

/// The run of letters at the end of the text, ignoring anything after it.
pub fn last_word(value: &str) -> &str {
    let trimmed = value.trim_end_matches(|c: char| !c.is_alphabetic());
    let start = trimmed
        .char_indices()
        .rev()
        .take_while(|(_, c)| c.is_alphabetic())
        .last()
        .map_or(trimmed.len(), |(i, _)| i);
    &trimmed[start..]
}

/// A confident replacement. Unknown words take a nearby word or the same word with its accents;
/// a known word changes only for its clearly preferred accented form or a whitelisted apostrophe.
pub fn best(original: &str, known: bool, candidates: &[Candidate], strong: bool) -> Option<String> {
    if original.is_empty() {
        return None;
    }
    let length = original.chars().count();
    let own = candidates
        .iter()
        .filter(|c| same(&c.text, original) && c.confidence.is_finite())
        .fold(-1.0f32, |best, c| best.max(c.confidence));
    let mut distinct: Vec<(Vec<char>, &Candidate)> = Vec::new();
    for c in candidates {
        if !c.known || !c.confidence.is_finite() || c.confidence < 0.185 {
            continue;
        }
        let whitelist = c.confidence >= WHITELIST;
        let accents = accents_only(original, &c.text);
        let eligible = if whitelist {
            !known || apostrophe_only(original, &c.text)
        } else if known {
            accents && own >= 0.0 && c.confidence - own >= 0.1
        } else {
            one_edit(original, &c.text)
                || accents
                || (strong && length >= 5 && c.confidence >= 0.3 && two_misses(original, &c.text))
        };
        if !eligible || length < if whitelist || accents { 2 } else { 3 } {
            continue;
        }
        let key = lower(&c.text);
        match distinct.iter_mut().find(|(k, _)| *k == key) {
            Some(entry) if c.confidence > entry.1.confidence => entry.1 = c,
            Some(_) => {}
            None => distinct.push((key, c)),
        }
    }
    distinct.sort_by(|a, b| b.1.confidence.total_cmp(&a.1.confidence));
    let top = distinct.first()?.1;
    // Two accented forms of one word both beat the bare one.
    let clear = distinct.len() == 1
        || top.confidence >= WHITELIST
        || top.confidence - distinct[1].1.confidence >= 0.02
        || (accents_only(original, &top.text) && accents_only(original, &distinct[1].1.text));
    clear.then(|| match_case(original, &top.text))
}
