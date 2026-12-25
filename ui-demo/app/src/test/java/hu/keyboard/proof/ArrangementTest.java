// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import org.junit.Test;

public class ArrangementTest {
  private static final List<List<String>> ROWS =
      List.of(letters("QWERTYUIOP"), letters("ASDFGHJKL"), letters("ZXCVBNM"));

  private static List<String> letters(String value) {
    return List.of(value.split(""));
  }

  @Test
  public void splitRepeatsTheMiddleKeys() {
    var slots = Arrangement.split(ROWS, "shift", "123", true, false);
    assertEquals(2, slots.stream().filter(s -> s.label().equals("G")).count());
    assertEquals(2, slots.stream().filter(s -> s.label().equals("V")).count());
    assertEquals(1, slots.stream().filter(s -> s.label().equals("T")).count());
  }

  @Test
  public void keysStayOnScreenAndNeverOverlap() {
    for (boolean landscape : new boolean[] {true, false})
      for (boolean address : new boolean[] {true, false}) {
        check(Arrangement.split(ROWS, "shift", "123", landscape, address));
        check(Arrangement.landscape(ROWS, "shift", "123", address));
      }
  }

  private static void check(List<Arrangement.Slot> slots) {
    for (var a : slots) {
      assertTrue(a.label(), a.left() >= 0 && a.right() <= 1179 && a.right() > a.left());
      for (var b : slots)
        if (a != b && a.top() == b.top())
          assertTrue(a.label() + b.label(), a.right() <= b.left() || b.right() <= a.left());
    }
  }
}
