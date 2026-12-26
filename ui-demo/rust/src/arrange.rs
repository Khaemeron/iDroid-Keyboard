// SPDX-License-Identifier: GPL-3.0-only
//! Key positions for the landscape and split layouts, in the keyboard's 1179-unit coordinates.

const W: f32 = 1179.0;

pub struct Slot {
    pub label: String,
    pub rect: [f32; 4],
}

#[derive(Default)]
struct Board {
    slots: Vec<Slot>,
    top: f32,
    height: f32,
}

impl Board {
    fn add(&mut self, label: &str, left: f32, width: f32) {
        self.slots.push(Slot {
            label: label.to_owned(),
            rect: [left, self.top, left + width, self.top + self.height],
        });
    }

    fn row(&mut self, index: usize, landscape: bool) {
        let index = index as f32;
        self.top = if landscape {
            1684.0 + 224.0 * index
        } else {
            1728.0 + 162.0 * index
        };
        self.height = if landscape { 181.0 } else { 132.0 };
    }

    fn centered(&mut self, labels: &[String], span: f32, unit: f32, gap: f32) {
        let n = labels.len() as f32;
        let width = unit.min((span - (n - 1.0) * gap) / n);
        let left = (W - n * width - (n - 1.0) * gap) / 2.0;
        for (i, label) in labels.iter().enumerate() {
            self.add(label, left + i as f32 * (width + gap), width);
        }
    }
}

/// The full-width landscape keyboard. `rows` holds the three upper rows of characters.
pub fn landscape(rows: &[Vec<String>], side: &str, mode: &str, address: bool) -> Vec<Slot> {
    let mut a = Board::default();
    for r in 0..2 {
        a.row(r, true);
        a.centered(&rows[r], 935.5, 85.0, 9.5);
    }
    a.row(2, true);
    a.add(side, 122.0, 110.0);
    let n = rows[2].len();
    a.centered(&rows[2], 652.0, if n < 7 { 122.0 } else { 85.0 }, 9.5);
    a.add("delete", 947.0, 110.0);
    a.row(3, true);
    a.add("emoji", 122.0, 110.0);
    a.add(mode, 242.0, 110.0);
    if address {
        a.add("space", 362.0, 271.0);
        a.add("@", 643.0, 84.0);
    } else {
        a.add("space", 362.0, 365.0);
    }
    a.add(".", 737.0, 80.0);
    a.add("return", 827.0, 110.0);
    a.add("mic", 947.0, 110.0);
    a.slots
}

/// Two halves for thumbs; a middle key of an odd row appears on both sides.
pub fn split(
    rows: &[Vec<String>],
    side: &str,
    mode: &str,
    landscape: bool,
    address: bool,
) -> Vec<Slot> {
    let mut a = Board::default();
    let margin = if landscape { 100.0f32 } else { 10.0 };
    let pitch = if landscape { 72.0f32 } else { 100.0 };
    let gap = if landscape { 10.0f32 } else { 9.0 };
    let (key, wide) = (pitch - gap, 1.35 * pitch);
    for (r, labels) in rows.iter().enumerate().take(3) {
        a.row(r, landscape);
        let n = labels.len();
        let half = 5.min((n + 1) / 2);
        // Eleven or more letters share none: five on the left, the rest on the right.
        let wide_row = n > 10;
        let rest = if wide_row { n - half } else { half };
        let offset = if r == 2 {
            1.5 * pitch
        } else if n % 2 == 1 && !wide_row {
            pitch / 2.0
        } else {
            0.0
        };
        for (i, label) in labels.iter().take(half).enumerate() {
            a.add(label, margin + offset + i as f32 * pitch, key);
        }
        let inset = if wide_row { 0.0 } else { offset };
        let right = W - margin - inset - (rest as f32 * pitch - gap);
        for (i, label) in labels[n - rest..].iter().enumerate() {
            a.add(label, right + i as f32 * pitch, key);
        }
    }
    a.row(2, landscape);
    a.add(side, margin, wide);
    a.add("delete", W - margin - wide, wide);

    a.row(3, landscape);
    let (small, left_end) = (0.85 * pitch, margin + 5.5 * pitch - gap);
    let emoji = margin + wide + gap;
    let space = emoji + small + gap;
    a.add(mode, margin, wide);
    a.add("emoji", emoji, small);
    let (right_start, enter) = (W - margin - 5.0 * pitch + gap, W - margin - wide);
    let mic = enter - gap - small;
    let right_end = mic - gap;
    if address {
        a.add("space", space, left_end - space - pitch);
        a.add("@", left_end - key, key);
        a.add("space", right_start, right_end - right_start - pitch);
        a.add(".", right_end - key, key);
    } else {
        a.add("space", space, left_end - space);
        a.add("space", right_start, right_end - right_start);
    }
    a.add("mic", mic, small);
    a.add("return", enter, wide);
    a.slots
}
