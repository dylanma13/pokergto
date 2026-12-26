package io.nolimit;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class MultiwayTest {
  private Hand hand(String street, String board) {
    return new Hand(
        new Settings(
            "Drill",
            3,
            "BTN",
            100,
            100,
            "Nit",
            street,
            "Facing bet",
            "As Qd",
            board,
            10,
            true,
            false),
        441,
        .25,
        .25);
  }

  @Test
  void exhaustiveTwoOpponentEquityMatchesDoubleLoopWithBlockersAndTies() {
    var h = hand("River", "Ac 5s 5c 3d 7h");
    var ranges = new Ranges(h, h.hero, true);
    var hole = h.seats[0].cards;
    var board = h.board();
    var result = ThreeWay.count(hole, ranges).equity();
    int score = Cards.score(hole[0], hole[1], board);
    long dead = Ranges.mask(hole);
    double mass = 0, won = 0, uniform = 0;
    int count = 0;
    for (int a : ranges.seats[1].legal)
      if ((Ranges.bits(a) & dead) == 0) {
        int left = Cards.score(a / 52, a % 52, board);
        for (int b : ranges.seats[2].legal)
          if ((Ranges.bits(b) & (dead | Ranges.bits(a))) == 0) {
            int right = Cards.score(b / 52, b % 52, board);
            double w = ranges.seats[1].weights[a] * ranges.seats[2].weights[b];
            double share =
                Math.max(left, right) > score
                    ? 0
                    : 1. / (1 + (left == score ? 1 : 0) + (right == score ? 1 : 0));
            count++;
            mass += w;
            won += w * share;
            uniform += share;
          }
      }
    assertEquals(990 * 903, count);
    assertEquals(count, result.count());
    assertEquals(uniform / count, result.uniform(), 1e-10);
    assertEquals(won / mass, result.weighted(), 1e-10);
  }

  @Test
  void threeWayChopAndUnequalSidePots() {
    var h = hand("River", "Ah Kh Qh Jh Th");
    assertFalse(AllIn.applies(h));
    for (int k = 0; k < 3; k++) {
      var s = h.seats[k];
      s.paid = s.street = new int[] {20, 60, 100}[k];
      s.stack = k == 0 ? 80 : 0;
      s.initial = s.stack + s.paid;
      s.pending = k == 0;
    }
    h.price = 100;
    assertTrue(AllIn.applies(h));
    var result = Coach.grade(h, "Call", 0);
    assertEquals(1. / 3, result.equity(), 1e-11);
    assertEquals(1. / 3, result.analysis().rangeEquity(), 1e-11);
    assertEquals(2, result.analysis().chosenEv(), 1e-11);
    assertTrue(result.accepted());
    h.seats[2].stack = 50;
    h.seats[2].pending = true;
    h.seats[2].street = h.seats[2].paid = 40;
    assertFalse(AllIn.applies(h));
  }

  @Test
  void flopAndTurnCountsIncludeEachOrderedOpponentExactlyOnce() {
    for (String street : List.of("Flop", "Turn")) {
      var h = hand(street, street.equals("Flop") ? "2s 5h Qc" : "2s 5h Qc 8c");
      var r = ThreeWay.count(h.seats[0].cards, new Ranges(h, 0, true)).equity();
      assertEquals(990 * 903 * (h.round == 1 ? 1081 : 46), r.count());
      assertTrue(r.weighted() > 0 && r.weighted() < 1);
    }
  }

  @Test
  void pairedWeightingMatchesDirectResidualsAndPreservesConstantDifferences() {
    var totals = new ActionValues(3);
    double[] values = {1, 4, 9, 14};
    double[] w = {1, 2, 1, 4};
    for (int i = 0; i < 4; i++) totals.add(new double[] {values[i], values[i] + 2, 3}, w[i]);
    assertEquals(74. / 8, totals.mean[0], 1e-10);
    assertEquals(0, totals.error(2), 1e-12);
    double sum = 0;
    for (int i = 0; i < 4; i++) sum += Math.pow((values[i] - totals.mean[0]) * w[i], 2);
    assertEquals(Math.sqrt(sum * 4 / 3) / 8, totals.error(0), 1e-10);
    assertEquals(totals.error(0), totals.gapError(0, 2), 1e-10);
    assertEquals(0, totals.gapError(0, 1), 1e-7);
    assertEquals(64. / 22, totals.effectiveSize(), 1e-12);
  }

  @Test
  void normalizersAccountForEveryBlockedPairOnce() {
    int[] deck = Cards.remaining(Cards.parse("6s 7h 5d"));
    var d = new Ranges.Distribution(deck, i -> i % 11 == 0 ? 27 : .01);
    long mask = 0;
    for (int i = 0; i < 16; i++) {
      mask |= 1L << deck[i];
      double sum = 0;
      int legal = 0;
      for (int p : d.legal)
        if ((mask & Ranges.bits(p)) == 0) {
          sum += d.weights[p];
          legal++;
        }
      assertEquals(sum * d.legal.length / d.sum / legal, d.remainingRatio(mask), 1e-11);
    }
  }
}
