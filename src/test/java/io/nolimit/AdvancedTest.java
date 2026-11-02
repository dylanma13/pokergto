package io.nolimit;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class AdvancedTest {
  private Hand setup(
      int n, String position, String street, String spot, String hole, String board) {
    return new Hand(
        new Settings("Drill", n, position, 100, 100, "GTO", street, spot, hole, board, 10),
        8,
        .3,
        .3);
  }

  @Test
  void compareRankSweepToExplicitBlockerAndTieEnumeration() {
    for (String board : List.of("Ks 7h 8c Ad 2s", "As Ks Qs Js Ts", "3c 3s 3d 9h 9s")) {
      Hand h = setup(2, "BB", "River", "Facing bet", "9d Kh", board);
      int[] hand = h.seats[h.hero].cards;
      int[] deck = Cards.remaining(hand, h.board());
      int score = Cards.score(hand[0], hand[1], h.board());
      Ranges dist = new Ranges(h, h.hero, false);
      var opponent = dist.seats[1 - h.hero];
      double mass = 0, expect = 0;
      for (int i = 1; i < deck.length; i++)
        for (int j = 0; j < i; j++) {
          double w = opponent.weights[Ranges.pair(deck[i], deck[j])];
          int result = Integer.compare(score, Cards.score(deck[i], deck[j], h.board()));
          expect += (result + 1) * w * .5;
          mass += w;
        }
      var r = new RiverCfr(h).solve(hand, 16).estimate();
      assertEquals(990, r.samples());
      assertEquals(expect / mass, r.equity(), 1e-9);
      double cost = h.owed(h.seats[h.hero]) / 10.;
      var call = r.lines().stream().filter(a -> a.action() == 0).findFirst().orElseThrow();
      assertEquals(r.equity() * (cost + h.pot() / 10.) - cost, call.ev(), 1e-8);
    }
  }

  @Test
  void riverBestResponseGapContractsOnReferenceGame() {
    Hand h = setup(2, "BB", "River", "Facing bet", "9h Kh", "Ks 7h 8c Ad 2s");
    var quick = new RiverCfr(h).solve(h.seats[h.hero].cards, 8);
    var longer = new RiverCfr(h).solve(h.seats[h.hero].cards, 256);
    assertTrue(quick.nashConv() > 0.1);
    assertTrue(longer.nashConv() < .03);
    assertTrue(longer.nashConv() < quick.nashConv() / 20);
    assertEquals(
        1, longer.estimate().lines().stream().mapToDouble(GameSearch.Line::frequency).sum(), 1e-9);
  }

  private GameSearch.Estimate runSearch(Hand h) {
    var s = new GameSearch(h, 42);
    s.train(2500);
    return s.evaluate(h.seats[h.hero].cards, 1024, 0);
  }

  @Test
  void noHiddenCardOrFutureRunoutLeakage() {
    Hand h = setup(6, "UTG", "Preflop", "Unopened", "As Ah", "");
    var a = runSearch(h);
    assertEquals(15, a.streetMask());
    assertEquals(6, h.live());
    assertEquals(3, setup(6, "BTN", "Preflop", "Unopened", "As Ah", "").live());
    for (int i = 0; i < h.seats.length; i++) if (i != h.hero) Arrays.fill(h.seats[i].cards, -1);
    Arrays.fill(h.runout, -1);
    assertEquals(a, runSearch(h));
  }

  @Test
  void sidePotsSplitIndependentlyIncludingFoldedMoney() {
    var t = new TreeState(setup(4, "BTN", "River", "Unopened", "As Ah", "4s 5c 7d 9c 2c"));
    t.live = 7;
    t.paid[0] = 100;
    t.paid[1] = 300;
    t.paid[2] = 400;
    t.paid[3] = 200;
    t.pot = 1000;
    int[] scores = {7, 5, 5, 9};
    // 40 main to seat 0, 50 split between 1 and 2, 10 uncalled to 2.
    assertEquals(30, t.payoff(0, scores, 0));
    assertEquals(-5, t.payoff(1, scores, 0));
    assertEquals(-5, t.payoff(2, scores, 0));
    assertEquals(-20, t.payoff(3, scores, 0));
  }

  @Test
  void onlineModelLearnsOnlyLegalActions() {
    Hand h = setup(2, "BB", "Flop", "Facing bet", "As Ah", "4s 5c 7d");
    var m = new PlayerModel();
    var x = PlayerModel.features(h, h.hero, 10, 40);
    double before = m.predict(x, true)[0];
    for (int i = 0; i < 60; i++) m.observe(x, 0, m.predict(x, true));
    assertEquals(60, m.observations);
    assertTrue(m.predict(x, true)[0] > before + .4);
    assertTrue(m.logLoss < m.baselineLoss);
    assertEquals(0, m.predict(x, false)[2]);
    x[5] = 0;
    assertArrayEquals(new double[] {0, 1, 0}, m.predict(x, false), 1e-9);
  }
}
