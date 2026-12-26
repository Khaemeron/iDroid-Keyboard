// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import static org.junit.Assert.assertEquals;

import java.util.List;
import org.junit.Test;

public class TypingExtrasTest {
  private static String kana(String romaji) {
    Kana kana = new Kana();
    for (char c : romaji.toCharArray()) kana.type(String.valueOf(c));
    return kana.result();
  }

  @Test
  public void romajiBecomesKana() {
    assertEquals("こんにちは", kana("konnichiha"));
    assertEquals("にほん", kana("nihon"));
    assertEquals("おんな", kana("onna"));
    assertEquals("ほん", kana("honn"));
    assertEquals("がっこう", kana("gakkou"));
    assertEquals("きょうと", kana("kyouto"));
    assertEquals("しんぶん", kana("shinbun"));
    assertEquals("コーヒー", Kana.katakana(kana("ko-hi-")));
  }

  @Test
  public void wordsAreLearnedAfterThreeUses() {
    String stored = "";
    for (int i = 0; i < 2; i++) stored = LearnedWords.add(stored, "duskwolf");
    assertEquals(List.of(), LearnedWords.known(stored));
    stored = LearnedWords.add(stored, "duskwolf");
    assertEquals(List.of("duskwolf"), LearnedWords.known(stored));
  }

  @Test
  public void clipboardHistoryExpiresAndStaysShort() {
    String stored = "";
    for (int i = 0; i < 8; i++) stored = ClipHistory.add(stored, "clip\n" + i, 1000 + i);
    assertEquals(6, ClipHistory.texts(stored, 2000).size());
    assertEquals("clip\n7", ClipHistory.texts(stored, 2000).get(0));
    assertEquals(List.of(), ClipHistory.texts(stored, 2000 + ClipHistory.LIFETIME_MS));
  }
}
