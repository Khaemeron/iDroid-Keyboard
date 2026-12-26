// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

/** The Rust side of {@link SwipeDecoder}. Without the library the Java code does the work. */
final class NativeSwipe {
  static final boolean AVAILABLE = load();

  private static boolean load() {
    try {
      System.loadLibrary("fenrir");
      return true;
    } catch (UnsatisfiedLinkError missing) {
      return false;
    }
  }

  static native long create(String words, int[] letters, int[] counts, int[] accented, int[] plain);

  static native int[] complete(long handle, String prefix, int limit);

  static native int[] decode(
      long handle, float[] trace, int[] codes, float[] centers, float keyWidth, int limit);

  private NativeSwipe() {}
}
