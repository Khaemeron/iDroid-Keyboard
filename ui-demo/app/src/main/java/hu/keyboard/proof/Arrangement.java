// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import java.util.ArrayList;
import java.util.List;

/** Key positions for the landscape and split layouts, in the keyboard's 1179-unit coordinates. */
final class Arrangement {
  private static final float W = 1179;

  record Slot(String label, float left, float top, float right, float bottom) {}

  private final List<Slot> slots = new ArrayList<>();
  private float top, height;

  private void add(String label, float left, float width) {
    slots.add(new Slot(label, left, top, left + width, top + height));
  }

  private void row(int index, boolean landscape) {
    top = landscape ? 1684 + 224 * index : 1728 + 162 * index;
    height = landscape ? 181 : 132;
  }

  private void centered(List<String> labels, float span, float unit, float gap) {
    int n = labels.size();
    float width = Math.min(unit, (span - (n - 1) * gap) / n);
    float left = (W - n * width - (n - 1) * gap) / 2;
    for (int i = 0; i < n; i++) add(labels.get(i), left + i * (width + gap), width);
  }

  /**
   * The full-width landscape keyboard. {@code rows} holds the characters of the three upper rows,
   * {@code side} is the key left of the third row and {@code mode} the page key in the bottom row.
   * The returned "emoji" and "mic" slots are the two utility keys.
   */
  static List<Slot> landscape(
      List<List<String>> rows, String side, String mode, boolean address) {
    Arrangement a = new Arrangement();
    a.row(0, true);
    a.centered(rows.get(0), 935.5f, 85, 9.5f);
    a.row(1, true);
    a.centered(rows.get(1), 935.5f, 85, 9.5f);
    a.row(2, true);
    a.add(side, 122, 110);
    int n = rows.get(2).size();
    a.centered(rows.get(2), 652, n < 7 ? 122 : 85, 9.5f);
    a.add("delete", 947, 110);
    a.row(3, true);
    a.add("emoji", 122, 110);
    a.add(mode, 242, 110);
    if (address) {
      a.add("space", 362, 271);
      a.add("@", 643, 84);
    } else a.add("space", 362, 365);
    a.add(".", 737, 80);
    a.add("return", 827, 110);
    a.add("mic", 947, 110);
    return a.slots;
  }

  /** Two halves for thumbs; a middle key of an odd row appears on both sides. */
  static List<Slot> split(
      List<List<String>> rows, String side, String mode, boolean landscape, boolean address) {
    Arrangement a = new Arrangement();
    float margin = landscape ? 100 : 10, pitch = landscape ? 72 : 100, gap = landscape ? 10 : 9;
    float key = pitch - gap, wide = 1.35f * pitch;
    for (int r = 0; r < 3; r++) {
      a.row(r, landscape);
      List<String> labels = rows.get(r);
      int n = labels.size(), half = Math.min(5, (n + 1) / 2);
      // Eleven or more letters (Nordic boards) share none: five on the left, the rest on the right.
      boolean wideRow = n > 10;
      int rest = wideRow ? n - half : half;
      float offset = r == 2 ? 1.5f * pitch : n % 2 == 1 && !wideRow ? pitch / 2 : 0;
      for (int i = 0; i < half; i++) a.add(labels.get(i), margin + offset + i * pitch, key);
      float right = W - margin - (wideRow ? 0 : offset) - (rest * pitch - gap);
      for (int i = 0; i < rest; i++) a.add(labels.get(n - rest + i), right + i * pitch, key);
    }
    a.row(2, landscape);
    a.add(side, margin, wide);
    a.add("delete", W - margin - wide, wide);

    a.row(3, landscape);
    float small = .85f * pitch, leftEnd = margin + 5.5f * pitch - gap;
    float emoji = margin + wide + gap, space = emoji + small + gap;
    a.add(mode, margin, wide);
    a.add("emoji", emoji, small);
    float rightStart = W - margin - 5 * pitch + gap, enter = W - margin - wide;
    float mic = enter - gap - small, rightEnd = mic - gap;
    if (address) {
      a.add("space", space, leftEnd - space - pitch);
      a.add("@", leftEnd - key, key);
      a.add("space", rightStart, rightEnd - rightStart - pitch);
      a.add(".", rightEnd - key, key);
    } else {
      a.add("space", space, leftEnd - space);
      a.add("space", rightStart, rightEnd - rightStart);
    }
    a.add("mic", mic, small);
    a.add("return", enter, wide);
    return a.slots;
  }
}
