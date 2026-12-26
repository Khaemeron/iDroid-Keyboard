// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import java.util.List;

/** Recently copied text, newest first, for one hour (memory.rs). */
final class ClipHistory {
  static final long LIFETIME_MS = 60 * 60 * 1000;

  static String add(String stored, String text, long now) {
    return text == null ? stored : NativeCore.addClip(stored, text, now);
  }

  static String prune(String stored, long now) {
    return NativeCore.pruneClips(stored, now);
  }

  static List<String> texts(String stored, long now) {
    return List.of(NativeCore.clipTexts(stored, now));
  }

  private ClipHistory() {}
}
