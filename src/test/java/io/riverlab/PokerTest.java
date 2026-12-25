package io.riverlab;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class PokerTest {
  @Test
  void allFiveCardFrequencies() {
    int[] counts = new int[9], board = new int[3];
    for (int a = 0; a < 52; a++)
      for (int b = 0; b < a; b++)
        for (int c = 0; c < b; c++)
          for (int d = 0; d < c; d++)
            for (int e = 0; e < d; e++) {
              board[0] = c;
              board[1] = d;
              board[2] = e;
              counts[Cards.score(a, b, board) >>> 20]++;
            }
    assertArrayEquals(
        new int[] {1302540, 1098240, 123552, 54912, 10200, 5108, 3744, 624, 40}, counts);
  }

  @Test
  void sevenCardScoreMatchesExhaustiveSubsets() {
    var rng = new SplittableRandom(8);
    int[] deck = Cards.remaining();
    for (int t = 0; t < 10000; t++) {
      Cards.shuffle(deck, 7, rng);
      int best = 0;
      for (int i = 0; i < 7; i++)
        for (int j = 0; j < i; j++) {
          int[] five = new int[5];
          int k = 0;
          for (int x = 0; x < 7; x++) if (x != i && x != j) five[k++] = deck[x];
          best = Math.max(best, Cards.score(five[0], five[1], Arrays.copyOfRange(five, 2, 5)));
        }
      assertEquals(best, Cards.score(deck[0], deck[1], Arrays.copyOfRange(deck, 2, 7)));
    }
  }

  @Test
  void equityCountsTiesAndRejectsDuplicateCards() {
    assertEquals(.5, Cards.equity(Cards.parse("2h 3d"), Cards.parse("As Ks Qs Js Ts"), 1, 1));
    assertEquals(1, Cards.equity(Cards.parse("As Ks"), Cards.parse("Qs Js Ts 7h 7d"), 1, 1));
    assertThrows(IllegalArgumentException.class, () -> Cards.remaining(Cards.parse("Ah Ah")));
  }

  private Hand drill(int players) {
    return new Hand(
        new Settings(
            "Drill",
            players,
            "BTN",
            100,
            100,
            "TAG",
            "River",
            "Facing bet",
            "Ac Ad",
            "2s 3d 8h 9h Js",
            10),
        42,
        .3,
        .3);
  }

  @Test
  void sidePotsAndExcessReturn() {
    Hand h = drill(3);
    var a = h.seats[0];
    var b = h.seats[1];
    var c = h.seats[2];
    a.paid = 100;
    b.paid = 150;
    c.paid = 220;
    b.cards = Cards.parse("Kd Kc");
    c.cards = Cards.parse("Qh Qc");
    h.finish(true);
    assertEquals(300, a.won);
    assertEquals(100, b.won);
    assertEquals(70, c.won);
  }

  @Test
  void splitWithOddChipLeftOfButton() {
    Hand h = drill(3);
    h.runout = Cards.parse("As Ks Qs Js Ts");
    for (var s : h.seats) s.paid = 51;
    h.seats[2].folded = true;
    h.finish(true);
    assertEquals(76, h.seats[0].won);
    assertEquals(77, h.seats[1].won);
  }

  @Test
  void shortAllInDoesNotReopenBetting() {
    Hand h = drill(3);
    var a = h.seats[0];
    var b = h.seats[1];
    h.act("Raise", 200);
    b.stack = 220;
    h.act("Raise", 220);
    assertFalse(h.canRaise(a));
    assertEquals(20, h.owed(a));
    assertTrue(h.canRaise(h.seats[2]));
  }

  @Test
  void allInCallHasCorrectSignsAndValidStrategy() {
    for (int i = 0; i <= 10; i++) {
      var r = new StreetSolver(15, 5, 5, new double[0], 1).solve(i / 10., 250);
      assertEquals(1, Arrays.stream(r.frequency()).sum(), 1e-9);
      assertTrue(r.gap() < 1e-6);
      assertEquals(20 * i / 10.0 - 5, r.ev()[1], 1e-9);
      if (i == 0) assertEquals(1, r.frequency()[0]);
      if (i == 10) assertEquals(1, r.frequency()[1]);
    }
  }

  @Test
  void multiwayCalibrationAndTolerance() {
    var r = new StreetSolver(60.7, 20.2, 95.5, new double[] {40.4, 74.4, 95.5}, 8).solve(.375, 360);
    assertEquals(.375 * 80.9 - 20.2, r.ev()[1], 1e-8);
    var h = drill(2);
    h.runout = Cards.parse("Ah As 2d 4c 7d");
    var best = Coach.grade(h, "Call", 0).best();
    assertEquals("Raise", best.action());
    assertTrue(Coach.grade(h, "Raise", best.total() - 1).accepted());
  }

  @Test
  void estimatedStrategyIgnoresPrivateOpponentCards() {
    var h = drill(2);
    var a = Coach.grade(h, "Call", 0);
    h.seats[1].cards = Cards.parse("Jh Jc");
    var b = Coach.grade(h, "Call", 0);
    assertEquals(a, b);
    assertEquals(1, a.options().stream().mapToDouble(Coach.Option::frequency).sum(), 1e-8);
    assertTrue(a.options().stream().anyMatch(o -> o.action().equals("Raise")));
  }

  @Test
  void fullHandsTerminateAndConserveChips() {
    for (int t = 0; t < 120; t++) {
      int n = 2 + t % 8;
      var h =
          new Hand(
              new Settings(
                  "Hand",
                  n,
                  "Random",
                  Settings.DEPTHS.get(t % 12),
                  0,
                  t % 7 == 0 ? "GTO" : "Mixed",
                  "Random",
                  "Random",
                  "",
                  "",
                  10),
              t,
              .4,
              .25);
      while (!h.done) {
        var hero = h.seats[h.hero];
        assertEquals(h.hero, h.turn);
        assertTrue(h.step < 160);
        if (t % 4 == 0 && h.canRaise(hero))
          h.act(h.price == 0 ? "Bet" : "Raise", hero.street + hero.stack);
        else h.act(h.owed(hero) > 0 ? "Call" : "Check", 0);
        h.advance();
      }
      assertEquals(
          Arrays.stream(h.seats).mapToInt(s -> s.initial).sum(),
          Arrays.stream(h.seats).mapToInt(s -> s.stack).sum());
    }
  }
}
