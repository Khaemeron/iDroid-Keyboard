// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

/** Romaji typed on QWERTY, composed into kana by Rust (kana.rs). No kanji conversion. */
final class Kana {
  // done, pending, spare, shown, result
  private String[] state = {"", "", "0", "", ""};

  boolean composing() {
    return !state[0].isEmpty() || !state[1].isEmpty();
  }

  /** Whether this key belongs to the composition. */
  static boolean accepts(String key) {
    if (key.length() != 1) return false;
    char c = Character.toLowerCase(key.charAt(0));
    return (c >= 'a' && c <= 'z') || c == '-' || c == '\'';
  }

  void type(String key) {
    send(key.charAt(0));
  }

  void delete() {
    send('\0');
  }

  private void send(char key) {
    state = NativeCore.kana(new String[] {state[0], state[1], state[2]}, key);
  }

  /** What the field shows while composing. */
  String shown() {
    return state[3];
  }

  /** The finished text: a lone trailing "n" is ん. */
  String result() {
    return state[4];
  }

  static String katakana(String hiragana) {
    return NativeCore.katakana(hiragana);
  }

  void clear() {
    state = new String[] {"", "", "0", "", ""};
  }
}
