package io.nolimit;

import java.util.*;

/** Independent nested enumeration for checking the fast all-hands sweep. */
public class EquityAudit {
  static double reference(int[] hole, int[] visible) {
    int[] deck = Cards.remaining(hole, visible), board = Arrays.copyOf(visible, 5);
    long points = 0, worlds = 0;
    // Opponent first, then each unordered completion of the public board.
    for (int i = 1; i < deck.length; i++)
      for (int j = 0; j < i; j++) {
        for (int u = 0; u < (visible.length < 5 ? deck.length : 1); u++) {
          if (visible.length < 5) {
            if (u == i || u == j) continue;
            board[4] = deck[u];
          }
          for (int v = 0; v < (visible.length == 3 ? u : 1); v++) {
            if (visible.length == 3) {
              if (v == i || v == j) continue;
              board[3] = deck[v];
            }
            points +=
                1
                    + Integer.compare(
                        Cards.score(hole[0], hole[1], board), Cards.score(deck[i], deck[j], board));
            worlds++;
          }
        }
      }
    long expected =
        switch (visible.length) {
          case 3 -> 1070190;
          case 4 -> 45540;
          case 5 -> 990;
          default -> 0;
        };
    if (worlds != expected) throw new AssertionError("World count " + worlds);
    return points / (2. * worlds);
  }

  public static void main(String[] args) {
    System.out.println(
        "hole,board,worlds,legacy128,sweep,reference,legacy_error_pp,sweep_error_pp");
    // Fixed examples plus a reproducible shuffled sample.
    List<String> cases =
        new ArrayList<>(
            List.of(
                "As Js Qs 7h Ts",
                "2c Jd 2h 9c Ts Qh",
                "5s 7h 3c 6d 9h",
                "As 2c 3h 4s Td",
                "6d 6s 6c Jc Jh 2c",
                "2h 3h As Ks Qs Js"));
    int[] deck = Cards.remaining();
    var rng = new SplittableRandom(5071);
    for (int i = 0; i < 18; i++) {
      Cards.shuffle(deck, 6, rng);
      cases.add(String.join(" ", Cards.names(Arrays.copyOf(deck, 5 + i % 2))));
    }
    for (String line : cases) {
      int[] all = Cards.parse(line), board = Arrays.copyOfRange(all, 2, all.length);
      // V4 visited a higher card ID first in Ranges.compute.
      int[] hole = {Math.max(all[0], all[1]), Math.min(all[0], all[1])};
      double ref = reference(hole, board);
      double legacy = Cards.equity(hole, board, 1, 128);
      double fast = Ranges.strengths(board)[Ranges.pair(hole[0], hole[1])];
      System.out.printf(
          Locale.ROOT,
          "%s,%s,%d,%.9f,%.9f,%.9f,%.9f,%.9f%n",
          line.substring(0, 5),
          line.substring(6),
          board.length == 3 ? 1070190 : 45540,
          legacy,
          fast,
          ref,
          100 * Math.abs(legacy - ref),
          100 * Math.abs(fast - ref));
      if (Math.abs(ref - fast) > 1e-12) throw new AssertionError(line);
    }
  }
}
