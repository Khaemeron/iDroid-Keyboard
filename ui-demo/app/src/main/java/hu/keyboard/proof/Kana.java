// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import java.util.HashMap;
import java.util.Map;

/** Romaji typed on QWERTY, composed into kana. No kanji conversion: that needs a large dictionary. */
final class Kana {
  private static final Map<String, String> TABLE = new HashMap<>();

  private static void row(String consonant, String kana) {
    String[] each = kana.split(" ");
    for (int i = 0; i < 5; i++)
      if (!each[i].equals("-")) TABLE.put(consonant + "aiueo".charAt(i), each[i]);
  }

  private static void glide(String consonant, String kana) {
    TABLE.put(consonant + "ya", kana + "ゃ");
    TABLE.put(consonant + "yu", kana + "ゅ");
    TABLE.put(consonant + "yo", kana + "ょ");
  }

  static {
    row("", "あ い う え お");
    row("k", "か き く け こ");
    row("s", "さ し す せ そ");
    row("t", "た ち つ て と");
    row("n", "な に ぬ ね の");
    row("h", "は ひ ふ へ ほ");
    row("m", "ま み む め も");
    row("y", "や - ゆ いぇ よ");
    row("r", "ら り る れ ろ");
    row("w", "わ うぃ - うぇ を");
    row("g", "が ぎ ぐ げ ご");
    row("z", "ざ じ ず ぜ ぞ");
    row("d", "だ ぢ づ で ど");
    row("b", "ば び ぶ べ ぼ");
    row("p", "ぱ ぴ ぷ ぺ ぽ");
    row("f", "ふぁ ふぃ ふ ふぇ ふぉ");
    row("v", "ゔぁ ゔぃ ゔ ゔぇ ゔぉ");
    row("j", "じゃ じ じゅ じぇ じょ");
    row("sh", "しゃ し しゅ しぇ しょ");
    row("ch", "ちゃ ち ちゅ ちぇ ちょ");
    row("x", "ぁ ぃ ぅ ぇ ぉ");
    TABLE.put("tsu", "つ");
    TABLE.put("xtsu", "っ");
    TABLE.put("xya", "ゃ");
    TABLE.put("xyu", "ゅ");
    TABLE.put("xyo", "ょ");
    for (String[] g : new String[][] {{"k", "き"}, {"s", "し"}, {"t", "ち"}, {"n", "に"},
        {"h", "ひ"}, {"m", "み"}, {"r", "り"}, {"g", "ぎ"}, {"z", "じ"}, {"j", "じ"},
        {"d", "ぢ"}, {"b", "び"}, {"p", "ぴ"}}) glide(g[0], g[1]);
    TABLE.put("-", "ー");
    TABLE.put(".", "。");
    TABLE.put(",", "、");
  }

  private final StringBuilder done = new StringBuilder();
  private final StringBuilder pending = new StringBuilder();

  // After "nn" gave ん, the second n can still start a syllable ("onna" is おんな).
  private boolean spare;

  boolean composing() {
    return done.length() > 0 || pending.length() > 0;
  }

  /** Whether this key belongs to the composition. */
  static boolean accepts(String key) {
    if (key.length() != 1) return false;
    char c = Character.toLowerCase(key.charAt(0));
    return (c >= 'a' && c <= 'z') || c == '-' || c == '\'';
  }

  void type(String key) {
    char next = Character.toLowerCase(key.charAt(0));
    if (spare) {
      spare = false;
      if ("aiueoy".indexOf(next) < 0) pending.setLength(0);
    }
    pending.append(next);
    convert();
  }

  private void convert() {
    while (pending.length() > 0) {
      String p = pending.toString();
      String kana = TABLE.get(p);
      if (kana != null) {
        done.append(kana);
        pending.setLength(0);
        return;
      }
      if (startsSomething(p)) return;
      char first = p.charAt(0);
      if (first == 'n') {
        done.append('ん');
        if (p.equals("nn")) {
          pending.setLength(1);
          spare = true;
          return;
        }
        pending.delete(0, p.length() > 1 && p.charAt(1) == '\'' ? 2 : 1);
      } else if (p.length() > 1 && first == p.charAt(1)) {
        done.append('っ');
        pending.deleteCharAt(0);
      } else {
        done.append(first);
        pending.deleteCharAt(0);
      }
    }
  }

  private static boolean startsSomething(String prefix) {
    for (String key : TABLE.keySet()) if (key.startsWith(prefix)) return true;
    return false;
  }

  /** What the field shows while composing. */
  String shown() {
    return done.toString() + (spare ? "" : pending);
  }

  /** The finished text: a lone trailing "n" is ん. */
  String result() {
    String tail = spare ? "" : pending.toString();
    return done + (tail.equals("n") ? "ん" : tail);
  }

  static String katakana(String hiragana) {
    StringBuilder out = new StringBuilder(hiragana.length());
    for (int i = 0; i < hiragana.length(); i++) {
      char c = hiragana.charAt(i);
      out.append(c >= 'ぁ' && c <= 'ゖ' ? (char) (c + 0x60) : c);
    }
    return out.toString();
  }

  void delete() {
    if (spare) {
      spare = false;
      pending.setLength(0);
    }
    StringBuilder from = pending.length() > 0 ? pending : done;
    if (from.length() > 0) from.setLength(from.length() - 1);
  }

  void clear() {
    done.setLength(0);
    pending.setLength(0);
    spare = false;
  }
}
