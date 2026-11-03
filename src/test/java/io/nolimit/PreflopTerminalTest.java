package io.nolimit;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PreflopTerminalTest {
  @Test
  void foldAndCallBranchesUseThePotBeforeRaising() {
    var h =
        new Hand(
            new Settings("Drill", 2, "BTN", 10, 10, "Nit", "Preflop", "Unopened", "Ad Kd", "", 10),
            23,
            .3,
            .3);
    var tree = new TreeState(h);
    var ranges = new Ranges(h, h.hero, false);
    int[] cards = h.seats[0].cards;
    int pair = Ranges.pair(cards[0], cards[1]);
    assertNull(PreflopTerminal.evaluate(tree, 25, pair, ranges, (s, p) -> .6));
    var result = PreflopTerminal.evaluate(tree, 100, pair, ranges, (s, p) -> .6);
    double callValue = PreflopEquity.random[pair] * 20 - 9.5;
    assertEquals(.6, result.folds(), 1e-11);
    assertEquals(.6 * 1.5 + .4 * callValue, result.value(), 1e-11);
  }

  @Test
  void sampleCountDoesNotChangeTheAllInResult() {
    var h =
        new Hand(
            new Settings(
                "Drill",
                2,
                "BTN",
                10,
                10,
                "Nit",
                "Preflop",
                "Unopened",
                "Ac Qc",
                "",
                10,
                true,
                false),
            51,
            .30,
            .30);
    var solver = new GameSearch(h, 9, true);
    solver.train(2048);
    var small = solver.evaluate(h.seats[0].cards, 256, 0).lines().getLast();
    var large = solver.evaluate(h.seats[0].cards, 8192, 0).lines().getLast();
    assertEquals(100, small.action());
    assertEquals(0, small.stderr(), 1e-12);
    assertEquals(small.ev(), large.ev(), 1e-12);
    assertEquals(small.foldThrough(), large.foldThrough(), 1e-12);
    assertTrue(small.foldThrough() > .5 && small.foldThrough() < 1);
  }
}
