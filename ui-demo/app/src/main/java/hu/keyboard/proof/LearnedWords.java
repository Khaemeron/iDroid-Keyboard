// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Words the dictionary lacks, counted until used often enough. Stored as "word TAB count" lines. */
final class LearnedWords {
  static final int THRESHOLD = 3, CAPACITY = 500;

  private static Map<String, Integer> parse(String stored) {
    Map<String, Integer> counts = new LinkedHashMap<>();
    for (String line : stored.split("\n")) {
      int tab = line.indexOf('\t');
      if (tab > 0)
        try {
          counts.put(line.substring(0, tab), Integer.parseInt(line.substring(tab + 1)));
        } catch (NumberFormatException ignored) {
          // A damaged line is simply forgotten.
        }
    }
    return counts;
  }

  /** The storage after one more use of the word. The least recently used word is dropped first. */
  static String add(String stored, String word) {
    if (word.codePointCount(0, word.length()) < 3
        || !word.codePoints().allMatch(Character::isLetter)) return stored;
    Map<String, Integer> counts = parse(stored);
    Integer before = counts.remove(word);
    counts.put(word, Math.min(THRESHOLD, before == null ? 1 : before + 1));
    while (counts.size() > CAPACITY) counts.remove(counts.keySet().iterator().next());
    StringBuilder out = new StringBuilder();
    counts.forEach((w, n) -> out.append(w).append('\t').append(n).append('\n'));
    return out.toString();
  }

  static List<String> known(String stored) {
    List<String> words = new ArrayList<>();
    parse(stored).forEach((w, n) -> {
      if (n >= THRESHOLD) words.add(w);
    });
    return words;
  }

  private LearnedWords() {}
}
