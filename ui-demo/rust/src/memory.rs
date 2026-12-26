// SPDX-License-Identifier: GPL-3.0-only
//! Learned words and clipboard history, both kept as small text stored by the app.

use base64::engine::general_purpose::STANDARD;
use base64::Engine;

const THRESHOLD: u32 = 3;
const CAPACITY: usize = 500;
const CLIPS: usize = 6;
const CLIP_LENGTH: usize = 2000;
const LIFETIME_MS: i64 = 60 * 60 * 1000;

fn counts(stored: &str) -> Vec<(&str, u32)> {
    stored
        .split('\n')
        .filter_map(|line| {
            let (word, count) = line.split_once('\t')?;
            Some((word, count.parse().ok()?)).filter(|_| !word.is_empty())
        })
        .collect()
}

/// The storage after one more use of the word. The least recently used word is dropped first.
pub fn learn(stored: &str, word: &str) -> String {
    if word.chars().count() < 3 || !word.chars().all(char::is_alphabetic) {
        return stored.to_owned();
    }
    let mut all = counts(stored);
    let before = all
        .iter()
        .position(|(w, _)| *w == word)
        .map(|i| all.remove(i).1);
    all.push((word, THRESHOLD.min(before.map_or(1, |n| n + 1))));
    let skip = all.len().saturating_sub(CAPACITY);
    all[skip..]
        .iter()
        .map(|(w, n)| format!("{w}\t{n}\n"))
        .collect()
}

pub fn learned(stored: &str) -> Vec<String> {
    counts(stored)
        .into_iter()
        .filter(|(_, n)| *n >= THRESHOLD)
        .map(|(w, _)| w.to_owned())
        .collect()
}

fn clips(stored: &str, now: i64) -> Vec<(i64, String)> {
    stored
        .split('\n')
        .filter_map(|line| {
            let (time, encoded) = line.split_once('\t')?;
            let time: i64 = time.parse().ok()?;
            let text = String::from_utf8(STANDARD.decode(encoded).ok()?).ok()?;
            Some((time, text)).filter(|_| now.saturating_sub(time) < LIFETIME_MS)
        })
        .collect()
}

fn write(entries: &[(i64, String)]) -> String {
    entries
        .iter()
        .map(|(time, text)| format!("{time}\t{}\n", STANDARD.encode(text)))
        .collect()
}

pub fn add_clip(stored: &str, text: &str, now: i64) -> String {
    if text.trim().is_empty() || text.encode_utf16().count() > CLIP_LENGTH {
        return stored.to_owned();
    }
    let mut all = clips(stored, now);
    all.retain(|(_, t)| t != text);
    all.insert(0, (now, text.to_owned()));
    all.truncate(CLIPS);
    write(&all)
}

pub fn prune_clips(stored: &str, now: i64) -> String {
    write(&clips(stored, now))
}

pub fn clip_texts(stored: &str, now: i64) -> Vec<String> {
    clips(stored, now).into_iter().map(|(_, t)| t).collect()
}
