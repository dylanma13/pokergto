package io.nolimit;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class MatchupTest {
  @Test
  void reversingHandsReversesWinnersAndKeepsSplits() {
    for (String shared : List.of("", "Ac 8c 7c", "Ac 8c 7c 6h", "Ac 8c 7c 6h 9h")) {
      int[] board = Cards.parse(shared);
      var a = Matchup.evaluate(Cards.parse("Ah Ad"), board, "Qs Qc");
      var b = Matchup.evaluate(Cards.parse("Qs Qc"), board, "Ah Ad");
      assertEquals(a.wins(), b.losses());
      assertEquals(a.losses(), b.wins());
      assertEquals(a.ties(), b.ties());
      int n = a.wins() + a.losses() + a.ties();
      assertEquals(
          switch (board.length) {
            case 0 -> 1712304;
            case 3 -> 990;
            case 4 -> 44;
            default -> 1;
          },
          n);
      if (!a.next().isEmpty()) {
        assertEquals(48 - board.length, a.next().size());
        assertEquals(
            (a.wins() + a.ties() * .5) / n,
            a.next().stream().mapToDouble(Matchup.Next::equity).average().orElseThrow(),
            1e-12);
      }
    }
  }

  @Test
  void fourToRoyalAndKnownCards() {
    var hero = Cards.parse("As 2c");
    var board = Cards.parse("Ks Qs Js 4h");
    var m = Matchup.evaluate(hero, board, "Kd Kh");
    assertEquals(
        1, m.next().stream().filter(n -> n.card().equals("Ts")).findFirst().orElseThrow().equity());
    for (String invalid : List.of("As Jd", "Ks 7c", "2s 2s", "Kh", "", "not a hand"))
      assertThrows(IllegalArgumentException.class, () -> Matchup.evaluate(hero, board, invalid));
  }
}
