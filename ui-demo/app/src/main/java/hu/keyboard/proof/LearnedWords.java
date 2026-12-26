// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import java.util.List;

/** Words the dictionary lacks, counted until used often enough (memory.rs). */
final class LearnedWords {
  static String add(String stored, String word) {
    return NativeCore.learn(stored, word);
  }

  static List<String> known(String stored) {
    return List.of(NativeCore.learned(stored));
  }

  private LearnedWords() {}
}
