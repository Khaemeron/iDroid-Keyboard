// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/** Recently copied text, newest first, for one hour. Stored as "time TAB base64" lines. */
final class ClipHistory {
  static final int CAPACITY = 6, MAX_LENGTH = 2000;
  static final long LIFETIME_MS = 60 * 60 * 1000;

  private record Entry(long time, String text) {}

  private static List<Entry> parse(String stored, long now) {
    List<Entry> entries = new ArrayList<>();
    for (String line : stored.split("\n")) {
      int tab = line.indexOf('\t');
      if (tab <= 0) continue;
      try {
        long time = Long.parseLong(line.substring(0, tab));
        if (now - time < LIFETIME_MS)
          entries.add(new Entry(time, new String(
              Base64.getDecoder().decode(line.substring(tab + 1)), StandardCharsets.UTF_8)));
      } catch (IllegalArgumentException ignored) {
        // A damaged line is simply forgotten.
      }
    }
    return entries;
  }

  private static String write(List<Entry> entries) {
    StringBuilder out = new StringBuilder();
    for (Entry e : entries)
      out.append(e.time).append('\t')
          .append(Base64.getEncoder().encodeToString(e.text.getBytes(StandardCharsets.UTF_8)))
          .append('\n');
    return out.toString();
  }

  static String add(String stored, String text, long now) {
    if (text == null || text.isBlank() || text.length() > MAX_LENGTH) return stored;
    List<Entry> entries = parse(stored, now);
    entries.removeIf(e -> e.text.equals(text));
    entries.add(0, new Entry(now, text));
    while (entries.size() > CAPACITY) entries.remove(entries.size() - 1);
    return write(entries);
  }

  /** The stored form without anything expired. */
  static String prune(String stored, long now) {
    return write(parse(stored, now));
  }

  static List<String> texts(String stored, long now) {
    List<String> texts = new ArrayList<>();
    for (Entry e : parse(stored, now)) texts.add(e.text);
    return texts;
  }

  private ClipHistory() {}
}
