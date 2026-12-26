// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class SwipeDecoderTest {
  private static Map<Integer, float[]> keys() {
    Map<Integer, float[]> keys = new HashMap<>();
    String[] rows = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
    float[] left = {68, 126, 242};
    for (int r = 0; r < 3; r++)
      for (int i = 0; i < rows[r].length(); i++)
        keys.put((int) rows[r].charAt(i), new float[] {left[r] + i * 115.9f, 1794 + r * 162});
    return keys;
  }

  private static List<float[]> swipe(String word) {
    List<float[]> points = new ArrayList<>();
    for (int i = 1; i < word.length(); i++) {
      float[] a = keys().get((int) word.charAt(i - 1)), b = keys().get((int) word.charAt(i));
      for (int s = 0; s <= 8; s++)
        points.add(new float[] {a[0] + (b[0] - a[0]) * s / 8 + 8, a[1] + (b[1] - a[1]) * s / 8 - 10});
    }
    return points;
  }

  @Test
  public void decodesWordsFromTheBundledEnglishList() throws Exception {
    SwipeDecoder decoder =
        new SwipeDecoder(
            Files.readAllLines(Path.of("src/main/assets/swipe/en.txt"), StandardCharsets.UTF_8));
    for (String word : List.of("the", "keyboard", "please", "phone", "would"))
      assertEquals(word, decoder.decode(swipe(word), keys(), 99.9f));
  }

  @Test
  public void returnsNothingWithoutAMatch() {
    SwipeDecoder decoder = new SwipeDecoder(List.of("zoo"));
    assertNull(decoder.decode(swipe("the"), keys(), 99.9f));
  }

  @Test
  public void rustAndJavaGiveTheSameAnswers() throws Exception {
    List<String> words =
        Files.readAllLines(Path.of("src/main/assets/swipe/en.txt"), StandardCharsets.UTF_8);
    SwipeDecoder java = new SwipeDecoder(words, false), rust = new SwipeDecoder(words, true);
    org.junit.Assert.assertTrue("Rust library not loaded", rust.usesRust());
    for (String word : List.of("the", "keyboard", "please", "phone", "would", "tomorrow", "quiz")) {
      assertEquals(java.decode(swipe(word), keys(), 99.9f, 4), rust.decode(swipe(word), keys(), 99.9f, 4));
      for (int length = 1; length <= word.length(); length++)
        assertEquals(
            java.complete(word.substring(0, length), 3), rust.complete(word.substring(0, length), 3));
    }
  }
}
