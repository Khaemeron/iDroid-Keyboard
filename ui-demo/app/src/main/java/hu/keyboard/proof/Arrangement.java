// SPDX-License-Identifier: GPL-3.0-only
package hu.keyboard.proof;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Key positions for the landscape and split layouts, computed in Rust (arrange.rs). */
final class Arrangement {
  record Slot(String label, float left, float top, float right, float bottom) {}

  static List<Slot> landscape(List<List<String>> rows, String side, String mode, boolean address) {
    return slots(NativeCore.arrange(join(rows), side, mode, false, true, address));
  }

  static List<Slot> split(
      List<List<String>> rows, String side, String mode, boolean landscape, boolean address) {
    return slots(NativeCore.arrange(join(rows), side, mode, true, landscape, address));
  }

  private static String join(List<List<String>> rows) {
    return rows.stream()
        .map(row -> String.join("\u001f", row))
        .collect(Collectors.joining("\u001e"));
  }

  private static List<Slot> slots(String encoded) {
    List<Slot> slots = new ArrayList<>();
    for (String line : encoded.split("\u001e")) {
      String[] f = line.split("\u001f");
      slots.add(new Slot(f[0], Float.parseFloat(f[1]), Float.parseFloat(f[2]),
          Float.parseFloat(f[3]), Float.parseFloat(f[4])));
    }
    return slots;
  }

  private Arrangement() {}
}
