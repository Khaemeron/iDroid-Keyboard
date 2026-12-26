// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import android.content.Context;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Matches the shape of a swipe against the key-to-key path of each word. Offline, no history. */
final class SwipeDecoder {
  private static final int N = 32;
  private static final Map<String, SwipeDecoder> LOADED = new ConcurrentHashMap<>();
  private static final Map<String, Boolean> REQUESTED = new ConcurrentHashMap<>();
  private static final ExecutorService LOADER = Executors.newSingleThreadExecutor();

  /** Most frequent first. */
  private final List<String> words;
  /** The same words as key sequences: lower case, no apostrophes. */
  private final List<int[]> letters = new ArrayList<>();

  SwipeDecoder(List<String> words) {
    this.words = words;
    for (String word : words)
      letters.add(word.toLowerCase(Locale.ROOT).codePoints().filter(Character::isLetter).toArray());
  }

  /** The decoder for a language, or null while it is still loading. */
  static SwipeDecoder get(Context context, String language) {
    SwipeDecoder ready = LOADED.get(language);
    if (ready == null && REQUESTED.putIfAbsent(language, true) == null) {
      Context app = context.getApplicationContext();
      LOADER.execute(
          () -> {
            try (var reader =
                new BufferedReader(
                    new InputStreamReader(
                        app.getAssets().open("swipe/" + language + ".txt"), StandardCharsets.UTF_8))) {
              LOADED.put(language, new SwipeDecoder(reader.lines().collect(java.util.stream.Collectors.toList())));
            } catch (java.io.FileNotFoundException none) {
              // No word list for this language: do not ask again.
            } catch (IOException failure) {
              REQUESTED.remove(language);
            }
          });
    }
    return ready;
  }

  private java.util.Set<String> lookup;

  /** Whether the list has this word, ignoring case. The index is built on first use. */
  boolean contains(String word) {
    if (lookup == null) {
      lookup = new java.util.HashSet<>(words.size() * 2);
      for (String each : words) lookup.add(each.toLowerCase(Locale.ROOT));
    }
    return lookup.contains(word.toLowerCase(Locale.ROOT));
  }

  /** Up to {@code limit} longer words starting with the prefix, most frequent first. */
  List<String> complete(String prefix, int limit) {
    List<String> found = new ArrayList<>();
    for (int i = 0; i < words.size() && found.size() < limit; i++) {
      String word = words.get(i);
      if (word.length() > prefix.length() && word.regionMatches(true, 0, prefix, 0, prefix.length()))
        found.add(word);
    }
    return found;
  }

  /** The key for a letter, falling back to its base letter for accented ones. */
  private static float[] center(Map<Integer, float[]> keys, int letter) {
    float[] key = keys.get(letter);
    if (key != null) return key;
    int base;
    if (letter == 'ł') base = 'l';
    else if (letter == 'ø') base = 'o';
    else if (letter == 'ß') base = 's';
    else base = Normalizer.normalize(new String(Character.toChars(letter)), Normalizer.Form.NFD).codePointAt(0);
    return keys.get(base);
  }

  private static float[][] resample(List<float[]> points) {
    float[] length = new float[points.size()];
    for (int i = 1; i < points.size(); i++)
      length[i] = length[i - 1] + distance(points.get(i), points.get(i - 1));
    float[][] out = new float[N][2];
    int j = 1;
    for (int k = 0; k < N; k++) {
      float target = length[length.length - 1] * k / (N - 1);
      while (j < points.size() - 1 && length[j] < target) j++;
      float[] a = points.get(j - 1), b = points.get(j);
      float segment = length[j] - length[j - 1];
      float f = segment > 0 ? Math.max(0, Math.min(1, (target - length[j - 1]) / segment)) : 0;
      out[k][0] = a[0] + f * (b[0] - a[0]);
      out[k][1] = a[1] + f * (b[1] - a[1]);
    }
    return out;
  }

  private static float distance(float[] a, float[] b) {
    return (float) Math.hypot(a[0] - b[0], a[1] - b[1]);
  }

  /** The best word for the traced points, or null. Points and key centers share one unit. */
  String decode(List<float[]> points, Map<Integer, float[]> keys, float keyWidth) {
    List<String> best = decode(points, keys, keyWidth, 1);
    return best.isEmpty() ? null : best.get(0);
  }

  /** Up to {@code limit} words for the traced points, best first. */
  List<String> decode(List<float[]> points, Map<Integer, float[]> keys, float keyWidth, int limit) {
    if (points.size() < 2) return new ArrayList<>();
    float[][] trace = resample(points);
    List<String> best = new ArrayList<>();
    List<Double> scores = new ArrayList<>();
    List<float[]> path = new ArrayList<>();
    for (int i = 0; i < words.size(); i++) {
      int[] word = letters.get(i);
      if (word.length < 2) continue;
      float[] first = center(keys, word[0]), last = center(keys, word[word.length - 1]);
      if (first == null || last == null
          || distance(trace[0], first) > keyWidth * 1.3f
          || distance(trace[N - 1], last) > keyWidth * 1.3f) continue;
      path.clear();
      for (int letter : word) {
        float[] key = center(keys, letter);
        if (key == null) break;
        path.add(key);
      }
      if (path.size() != word.length) continue;
      float[][] ideal = resample(path);
      float sum = 0;
      for (int k = 0; k < N; k++) sum += distance(trace[k], ideal[k]);
      double score = sum / N / keyWidth + 0.05 * Math.log(i + 1);
      if (best.size() == limit && score >= scores.get(limit - 1)) continue;
      int at = 0;
      while (at < scores.size() && scores.get(at) <= score) at++;
      scores.add(at, score);
      best.add(at, words.get(i));
      if (best.size() > limit) {
        best.remove(limit);
        scores.remove(limit);
      }
    }
    return best;
  }
}
