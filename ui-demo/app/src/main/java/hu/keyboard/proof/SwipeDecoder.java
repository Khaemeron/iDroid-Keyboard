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
  private static final Map<String, SwipeDecoder> LOADED = new ConcurrentHashMap<>();
  private static final Map<String, Boolean> REQUESTED = new ConcurrentHashMap<>();
  private static final ExecutorService LOADER = Executors.newSingleThreadExecutor();

  /** Most frequent first. */
  private final List<String> words;
  /** The Rust copy of the word list, or 0 for an empty one. */
  private final long nativeWords;

  SwipeDecoder(List<String> words) {
    this.words = words;
    nativeWords = words.isEmpty() ? 0 : createNative();
  }

  private long createNative() {
    StringBuilder joined = new StringBuilder();
    for (String word : words) joined.append(word.toLowerCase(Locale.ROOT)).append('\n');
    joined.setLength(joined.length() - 1);
    int[][] letters = new int[words.size()][];
    for (int i = 0; i < letters.length; i++)
      letters[i] = words.get(i).toLowerCase(Locale.ROOT).codePoints()
          .filter(Character::isLetter).toArray();
    int[] counts = java.util.Arrays.stream(letters).mapToInt(word -> word.length).toArray();
    int[] all = java.util.Arrays.stream(letters).flatMapToInt(java.util.Arrays::stream).toArray();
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
    if (nativeWords == 0) return new ArrayList<>();
    return words(NativeSwipe.complete(nativeWords, prefix.toLowerCase(Locale.ROOT), limit));
  }

  private static int base(int letter) {
    int base;
    if (letter == 'ł') base = 'l';
    else if (letter == 'ø') base = 'o';
    else if (letter == 'ß') base = 's';
    else base = Normalizer.normalize(new String(Character.toChars(letter)), Normalizer.Form.NFD).codePointAt(0);
    return base;
  }

  /** The best word for the traced points, or null. Points and key centers share one unit. */
  String decode(List<float[]> points, Map<Integer, float[]> keys, float keyWidth) {
    List<String> best = decode(points, keys, keyWidth, 1);
    return best.isEmpty() ? null : best.get(0);
  }

  /** Up to {@code limit} words for the traced points, best first. */
  List<String> decode(List<float[]> points, Map<Integer, float[]> keys, float keyWidth, int limit) {
    if (points.size() < 2 || nativeWords == 0) return new ArrayList<>();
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
}
