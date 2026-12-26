// SPDX-License-Identifier: GPL-3.0-only
//! The word-list work that runs on the typing thread: swipe decoding and word completion.

mod arrange;
mod bridge;
mod core_bridge;
mod correct;
mod kana;
mod memory;

use std::collections::HashMap;

/// Points per resampled path; matches SwipeDecoder.java.
const N: usize = 32;
type Point = [f32; 2];

pub struct Lexicon {
    /// Lower-case words, most frequent first.
    words: Vec<String>,
    /// Word indices in alphabetical order, so a prefix is one contiguous run.
    sorted: Vec<u32>,
    /// Every word's letters, back to back; `starts[i]..starts[i + 1]` is word i.
    letters: Vec<u16>,
    starts: Vec<u32>,
    /// Each distinct letter and the unaccented letter to fall back to.
    alphabet: Vec<(i32, i32)>,
}

fn distance(a: Point, b: Point) -> f32 {
    ((a[0] - b[0]) as f64).hypot((a[1] - b[1]) as f64) as f32
}

fn resample(points: &[Point], length: &mut Vec<f32>) -> [Point; N] {
    length.clear();
    length.push(0.0);
    for i in 1..points.len() {
        length.push(length[i - 1] + distance(points[i], points[i - 1]));
    }
    let mut out = [[0.0; 2]; N];
    let mut j = 1;
    for (k, sample) in out.iter_mut().enumerate() {
        let target = length[length.len() - 1] * k as f32 / (N - 1) as f32;
        while j < points.len() - 1 && length[j] < target {
            j += 1;
        }
        let (a, b) = (points[j - 1], points[j]);
        let segment = length[j] - length[j - 1];
        let f = if segment > 0.0 {
            ((target - length[j - 1]) / segment).clamp(0.0, 1.0)
        } else {
            0.0
        };
        *sample = [a[0] + f * (b[0] - a[0]), a[1] + f * (b[1] - a[1])];
    }
    out
}

impl Lexicon {
    /// `words` are lower case; `word_letters` holds each word's letters; `bases` maps an accented
    /// letter to its plain one.
    pub fn new(words: Vec<String>, word_letters: &[Vec<i32>], bases: &HashMap<i32, i32>) -> Self {
        let mut sorted: Vec<u32> = (0..words.len() as u32).collect();
        sorted.sort_by(|&a, &b| words[a as usize].cmp(&words[b as usize]));
        let mut letters = Vec::new();
        let mut starts = vec![0];
        let mut alphabet = Vec::new();
        let mut seen: HashMap<i32, u16> = HashMap::new();
        for word in word_letters {
            for &letter in word {
                let id = *seen.entry(letter).or_insert_with(|| {
                    alphabet.push((letter, *bases.get(&letter).unwrap_or(&letter)));
                    (alphabet.len() - 1) as u16
                });
                letters.push(id);
            }
            starts.push(letters.len() as u32);
        }
        Lexicon {
            words,
            sorted,
            letters,
            starts,
            alphabet,
        }
    }

    /// Indices of up to `limit` longer words starting with the prefix, most frequent first.
    pub fn complete(&self, prefix: &str, limit: usize) -> Vec<i32> {
        let mut found: Vec<u32> = Vec::with_capacity(limit + 1);
        if limit == 0 {
            return Vec::new();
        }
        let from = self
            .sorted
            .partition_point(|&i| self.words[i as usize].as_str() < prefix);
        for &i in &self.sorted[from..] {
            let word = &self.words[i as usize];
            if !word.starts_with(prefix) {
                break;
            }
            if word.len() == prefix.len() || (found.len() == limit && i >= found[limit - 1]) {
                continue;
            }
            let at = found.partition_point(|&other| other < i);
            found.insert(at, i);
            found.truncate(limit);
        }
        found.into_iter().map(|i| i as i32).collect()
    }

    /// Indices of up to `limit` words matching the traced points, best first.
    pub fn decode(
        &self,
        points: &[Point],
        keys: &HashMap<i32, Point>,
        key_width: f32,
        limit: usize,
    ) -> Vec<i32> {
        if points.len() < 2 || limit == 0 {
            return Vec::new();
        }
        let mut length = Vec::new();
        let trace = resample(points, &mut length);
        let centers: Vec<Option<Point>> = self
            .alphabet
            .iter()
            .map(|(letter, base)| keys.get(letter).or_else(|| keys.get(base)).copied())
            .collect();
        let near = key_width * 1.3;
        let mut best: Vec<(f64, i32)> = Vec::with_capacity(limit + 1);
        let mut path: Vec<Point> = Vec::new();
        'words: for i in 0..self.words.len() {
            let word = &self.letters[self.starts[i] as usize..self.starts[i + 1] as usize];
            if word.len() < 2 {
                continue;
            }
            let (Some(first), Some(last)) = (
                centers[word[0] as usize],
                centers[word[word.len() - 1] as usize],
            ) else {
                continue;
            };
            if distance(trace[0], first) > near || distance(trace[N - 1], last) > near {
                continue;
            }
            let penalty = 0.05 * ((i + 1) as f64).ln();
            let worst = if best.len() == limit {
                best[limit - 1].0
            } else {
                f64::INFINITY
            };
            // The list is in frequency order, so from here on no word can make the cut.
            if penalty >= worst {
                break;
            }
            path.clear();
            for &letter in word {
                match centers[letter as usize] {
                    Some(point) => path.push(point),
                    None => continue 'words,
                }
            }
            let ideal = resample(&path, &mut length);
            let mut sum = 0.0f32;
            for k in 0..N {
                sum += distance(trace[k], ideal[k]);
                // Distances only add up: give up once this word can no longer beat the worst.
                if (sum / N as f32 / key_width) as f64 + penalty >= worst {
                    continue 'words;
                }
            }
            let score = (sum / N as f32 / key_width) as f64 + penalty;
            let at = best.partition_point(|&(other, _)| other <= score);
            best.insert(at, (score, i as i32));
            best.truncate(limit);
        }
        best.into_iter().map(|(_, i)| i).collect()
    }
}
