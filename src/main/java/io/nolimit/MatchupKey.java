package io.nolimit;

import java.util.ArrayList;
import java.util.List;

/**
 * Stable identifiers for two disjoint two-card hands under all suit permutations and seat swaps.
 */
final class MatchupKey {
  private MatchupKey() {}

  private static final List<int[]> SUITS = permutations();

  private static List<int[]> permutations() {
    var all = new ArrayList<int[]>();
    for (int a = 0; a < 4; a++)
      for (int b = 0; b < 4; b++)
        for (int c = 0; c < 4; c++)
          if (a != b && b != c && c != a) all.add(new int[] {a, b, c, 6 - a - b - c});
    return List.copyOf(all);
  }

  private static int transform(int card, int[] suits) {
    return (card & ~3) | suits[card & 3];
  }

  // A negative result means the input hero is the second hand in the canonical record.
  static int signed(int first, int second) {
    if ((Ranges.bits(first) & Ranges.bits(second)) != 0)
      throw new IllegalArgumentException("Overlapping hands");
    int minimum = Integer.MAX_VALUE;
    boolean swap = false;
    for (int[] suits : SUITS) {
      int left = Ranges.pair(transform(first / 52, suits), transform(first % 52, suits));
      int right = Ranges.pair(transform(second / 52, suits), transform(second % 52, suits));
      int key = Math.min(left, right) * Ranges.PAIRS + Math.max(left, right);
      if (key < minimum) {
        minimum = key;
        swap = left > right;
      }
    }
    return swap ? -minimum : minimum;
  }
}
