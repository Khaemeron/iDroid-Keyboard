// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import static org.junit.Assert.assertEquals;

import java.util.List;
import org.junit.Test;

public class CompletionTest {
  @Test
  public void completesInFrequencyOrderAndSkipsTheTypedWord() {
    SwipeDecoder words = new SwipeDecoder(List.of("the", "keyboard", "key", "keys"));
    assertEquals(List.of("keyboard", "keys"), words.complete("Key", 2));
    assertEquals(List.of(), words.complete("zz", 2));
  }
}
