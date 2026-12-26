// SPDX-License-Identifier: GPL-3.0-only
//! Romaji typed on QWERTY, composed into kana. No kanji conversion.

use std::collections::HashMap;
use std::sync::OnceLock;

fn table() -> &'static HashMap<String, String> {
    static TABLE: OnceLock<HashMap<String, String>> = OnceLock::new();
    TABLE.get_or_init(|| {
        let mut t = HashMap::new();
        for (consonant, kana) in [
            ("", "あ い う え お"),
            ("k", "か き く け こ"),
            ("s", "さ し す せ そ"),
            ("t", "た ち つ て と"),
            ("n", "な に ぬ ね の"),
            ("h", "は ひ ふ へ ほ"),
            ("m", "ま み む め も"),
            ("y", "や - ゆ いぇ よ"),
            ("r", "ら り る れ ろ"),
            ("w", "わ うぃ - うぇ を"),
            ("g", "が ぎ ぐ げ ご"),
            ("z", "ざ じ ず ぜ ぞ"),
            ("d", "だ ぢ づ で ど"),
            ("b", "ば び ぶ べ ぼ"),
            ("p", "ぱ ぴ ぷ ぺ ぽ"),
            ("f", "ふぁ ふぃ ふ ふぇ ふぉ"),
            ("v", "ゔぁ ゔぃ ゔ ゔぇ ゔぉ"),
            ("j", "じゃ じ じゅ じぇ じょ"),
            ("sh", "しゃ し しゅ しぇ しょ"),
            ("ch", "ちゃ ち ちゅ ちぇ ちょ"),
            ("x", "ぁ ぃ ぅ ぇ ぉ"),
        ] {
            for (vowel, each) in "aiueo".chars().zip(kana.split(' ')) {
                if each != "-" {
                    t.insert(format!("{consonant}{vowel}"), each.to_owned());
                }
            }
        }
        for (romaji, kana) in [
            ("tsu", "つ"),
            ("xtsu", "っ"),
            ("xya", "ゃ"),
            ("xyu", "ゅ"),
            ("xyo", "ょ"),
            ("-", "ー"),
            (".", "。"),
            (",", "、"),
        ] {
            t.insert(romaji.to_owned(), kana.to_owned());
        }
        for (consonant, kana) in [
            ("k", "き"),
            ("s", "し"),
            ("t", "ち"),
            ("n", "に"),
            ("h", "ひ"),
            ("m", "み"),
            ("r", "り"),
            ("g", "ぎ"),
            ("z", "じ"),
            ("j", "じ"),
            ("d", "ぢ"),
            ("b", "び"),
            ("p", "ぴ"),
        ] {
            for (vowel, small) in [("ya", "ゃ"), ("yu", "ゅ"), ("yo", "ょ")] {
                t.insert(format!("{consonant}{vowel}"), format!("{kana}{small}"));
            }
        }
        t
    })
}

#[derive(Default)]
pub struct Kana {
    pub done: String,
    pub pending: String,
    /// After "nn" gave ん, the second n can still start a syllable ("onna" is おんな).
    pub spare: bool,
}

impl Kana {
    pub fn type_key(&mut self, key: char) {
        let next = key.to_lowercase().next().unwrap_or(key);
        if self.spare {
            self.spare = false;
            if !"aiueoy".contains(next) {
                self.pending.clear();
            }
        }
        self.pending.push(next);
        self.convert();
    }

    fn convert(&mut self) {
        while !self.pending.is_empty() {
            if let Some(kana) = table().get(&self.pending) {
                self.done.push_str(kana);
                self.pending.clear();
                return;
            }
            if table().keys().any(|k| k.starts_with(&self.pending)) {
                return;
            }
            let mut chars = self.pending.chars();
            let Some(first) = chars.next() else { return };
            let second = chars.next();
            if first == 'n' {
                self.done.push('ん');
                if self.pending == "nn" {
                    self.pending.truncate(1);
                    self.spare = true;
                    return;
                }
                self.pending.remove(0);
                if second == Some('\'') {
                    self.pending.remove(0);
                }
            } else if second == Some(first) {
                self.done.push('っ');
                self.pending.remove(0);
            } else {
                self.done.push(first);
                self.pending.remove(0);
            }
        }
    }

    pub fn shown(&self) -> String {
        format!(
            "{}{}",
            self.done,
            if self.spare { "" } else { &self.pending }
        )
    }

    /// The finished text: a lone trailing "n" is ん.
    pub fn result(&self) -> String {
        let tail = match self.pending.as_str() {
            _ if self.spare => "",
            "n" => "ん",
            other => other,
        };
        format!("{}{}", self.done, tail)
    }

    pub fn delete(&mut self) {
        if self.spare {
            self.spare = false;
            self.pending.clear();
        }
        if self.pending.pop().is_none() {
            self.done.pop();
        }
    }
}

pub fn katakana(hiragana: &str) -> String {
    hiragana
        .chars()
        .map(|c| match c {
            'ぁ'..='ゖ' => char::from_u32(c as u32 + 0x60).unwrap_or(c),
            _ => c,
        })
        .collect()
}
