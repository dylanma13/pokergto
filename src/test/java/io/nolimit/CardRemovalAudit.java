package io.nolimit;

import java.util.*;

/**
 * Compare sequential draws with and without importance correction against the exact joint product
 * on the same river. Includes concentrated ranges where a single blocker changes the probability of
 * another seat sharply.
 */
public final class CardRemovalAudit {
  public static void main(String[] args) {
    int cases = Integer.parseInt(args[0]), samples = Integer.parseInt(args[1]);
    var random = new SplittableRandom(Long.parseLong(args[2]));
    System.out.println(
        "case,board,hero,range,samples,effective_n,exact,unweighted,weighted,stderr");
    for (int i = 0; i < cases; i++) {
      String profile = i % 2 == 0 ? "Nit" : "LAG";
      boolean concentrated = i % 4 >= 2;
      var h =
          new Hand(
              new Settings(
                  "Drill",
                  3,
                  "BTN",
                  100,
                  100,
                  profile,
                  "River",
                  "Facing bet",
                  "",
                  "",
                  10,
                  true,
                  false),
              random.nextLong(),
              .3,
              .3);
      var ranges = new Ranges(h, h.hero, true);
      int[] hole = h.seats[0].cards, board = h.board();
      if (concentrated) {
        int[] cards = Cards.remaining(hole, board);
        Cards.shuffle(cards, 4, random);
        long hot = (1L << cards[0]) | (1L << cards[1]);
        for (int rival : new int[] {1, 2}) {
          var prior = ranges.seats[rival];
          ranges.seats[rival] =
              new Ranges.Distribution(
                  Cards.remaining(board),
                  p -> prior.weights[p] * ((hot & Ranges.bits(p)) == 0 ? .015 : 1));
        }
      }
      double exact = ThreeWay.count(hole, ranges).equity().weighted();
      int fixed = Ranges.pair(hole[0], hole[1]);
      int score = Cards.score(hole[0], hole[1], board);
      int[] rank = new int[Ranges.PAIRS], pairs = new int[3], runout = new int[5];
      for (int p : ranges.seats[1].legal) rank[p] = Cards.score(p / 52, p % 52, board);
      var measured = new ActionValues(1);
      double[] value = new double[1];
      double raw = 0;
      for (int n = 0; n < samples; n++) {
        double weight = ranges.deal(random, fixed, pairs, runout);
        int left = rank[pairs[1]], right = rank[pairs[2]];
        value[0] =
            Math.max(left, right) > score
                ? 0
                : 1. / (1 + (left == score ? 1 : 0) + (right == score ? 1 : 0));
        raw += value[0];
        measured.add(value, weight);
      }
      System.out.printf(
          Locale.ROOT,
          "%d,%s,%s,%s,%d,%.1f,%.10f,%.10f,%.10f,%.10f%n",
          i,
          String.join("", Cards.names(board)),
          String.join("", Cards.names(hole)),
          (concentrated ? "Focused-" : "") + profile,
          samples,
          measured.effectiveSize(),
          exact,
          raw / samples,
          measured.mean[0],
          measured.error(0));
    }
  }
}
