// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

/** Entry points into the Rust library (ui-demo/rust), which ships in every Fenrir APK. */
final class NativeCore {
  static {
    System.loadLibrary("fenrir");
  }

  static native String arrange(
      String rows, String side, String mode, boolean split, boolean landscape, boolean address);

  static native String[] kana(String[] state, char key);

  static native String katakana(String hiragana);

  static native String learn(String stored, String word);

  static native String[] learned(String stored);

  static native String addClip(String stored, String text, long now);

  static native String pruneClips(String stored, long now);

  static native String[] clipTexts(String stored, long now);

  static native String best(
      String original, boolean known, String[] texts, float[] confidence, float[] flags,
      boolean strong);

  static native boolean compare(int kind, String a, String b);

  static native String matchCase(String original, String replacement);

  static native String lastWord(String value);

  private NativeCore() {}
}
