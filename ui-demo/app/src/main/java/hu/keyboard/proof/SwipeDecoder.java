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

  /** The Rust copy of the word list, or 0 to do the work in Java. */
  private final long nativeWords;

  SwipeDecoder(List<String> words) {
    this(words, NativeSwipe.AVAILABLE);
  }

  SwipeDecoder(List<String> words, boolean useNative) {
    this.words = words;
    for (String word : words)
      letters.add(word.toLowerCase(Locale.ROOT).codePoints().filter(Character::isLetter).toArray());
    nativeWords = useNative && !words.isEmpty() ? createNative() : 0;
    if (nativeWords != 0) letters.clear(); // Rust holds them now
  }

  boolean usesRust() {
    return nativeWords != 0;
  }

  private long createNative() {
    StringBuilder joined = new StringBuilder();
    for (String word : words) joined.append(word.toLowerCase(Locale.ROOT)).append('\n');
    joined.setLength(joined.length() - 1);
    int[] counts = letters.stream().mapToInt(word -> word.length).toArray();
    int[] all = letters.stream().flatMapToInt(java.util.Arrays::stream).toArray();
    int[] accented = java.util.Arrays.stream(all).distinct().toArray();
    int[] plain = java.util.Arrays.stream(accented).map(SwipeDecoder::base).toArray();
    return NativeSwipe.create(joined.toString(), all, counts, accented, plain);
  }

  private List<String> words(int[] indices) {
    List<String> found = new ArrayList<>();
    if (indices != null) for (int i : indices) found.add(words.get(i));
    return found;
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
            } catch (IOException failure) {
              REQUESTED.remove(language);
            }
          });
    }
    return ready;
  }

  /** Up to {@code limit} longer words starting with the prefix, most frequent first. */
  List<String> complete(String prefix, int limit) {
    if (nativeWords != 0)
      return words(NativeSwipe.complete(nativeWords, prefix.toLowerCase(Locale.ROOT), limit));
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
    return key != null ? key : keys.get(base(letter));
  }

  private static int base(int letter) {
    int base;
    if (letter == 'ł') base = 'l';
    else if (letter == 'ø') base = 'o';
    else if (letter == 'ß') base = 's';
    else base = Normalizer.normalize(new String(Character.toChars(letter)), Normalizer.Form.NFD).codePointAt(0);
    return base;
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
    if (nativeWords != 0) {
      float[] trace = new float[points.size() * 2];
      for (int i = 0; i < points.size(); i++) System.arraycopy(points.get(i), 0, trace, i * 2, 2);
      int[] codes = new int[keys.size()];
      float[] centers = new float[keys.size() * 2];
      int at = 0;
      for (Map.Entry<Integer, float[]> key : keys.entrySet()) {
        codes[at] = key.getKey();
        System.arraycopy(key.getValue(), 0, centers, at++ * 2, 2);
      }
      return words(NativeSwipe.decode(nativeWords, trace, codes, centers, keyWidth, limit));
    }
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
