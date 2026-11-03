package io.nolimit;

import java.util.*;
import java.util.function.Supplier;

/** Standalone deterministic comparison. Run in separate JVMs for each thread count. */
public final class SolverAudit {
  static Hand spot(String street, String board) {
    return new Hand(
        new Settings("Drill", 2, "BB", 100, 100, "GTO", street, "Facing bet", "9h Kh", board, 10),
        8,
        .3,
        .3);
  }

  static Hand shove(int depth) {
    var h =
        new Hand(
            new Settings("Hand", 2, "BTN", depth, depth, "Nit", "Random", "Random", "", "", 10),
            443,
            .3,
            .3);
    h.act("Raise", depth * 10);
    h.advance(false);
    return h;
  }

  static Map<String, Double> response(int depth) {
    var h = shove(depth);
    var bot = h.seats[h.turn];
    var ranges = new Ranges(h, h.turn, true);
    var rates = new LinkedHashMap<String, Double>();
    // Average every possible private pair equally before conditioning on a specific human hand.
    for (int p : ranges.seats[h.turn].legal) {
      bot.cards = Ranges.hole(p);
      double eq = OpponentPolicy.equity(h, ranges);
      for (String name : Settings.PROFILES)
        if (!name.equals("GTO")) {
          bot.profile = name;
          var d = OpponentPolicy.decide(h, eq, new SplittableRandom(p));
          rates.merge(name, d.fold() / 1326, Double::sum);
        }
    }
    return rates;
  }

  private static void time(String fixture, Supplier<Object> run, int repetitions) {
    Object first = run.get();
    for (int i = -2; i < repetitions; i++) {
      long start = System.nanoTime();
      var result = run.get();
      long elapsed = System.nanoTime() - start;
      if (!first.equals(result)) throw new AssertionError("Unstable result for " + fixture);
      if (i >= 0)
        System.out.printf(
            Locale.ROOT,
            "%d,%s,%d,%.3f,%d%n",
            SolverPool.THREADS,
            fixture,
            i + 1,
            elapsed / 1e6,
            result.hashCode());
    }
  }

  public static void main(String[] args) {
    if (args.length > 0 && args[0].equals("bots")) {
      System.out.println("bb,profile,fold_probability");
      for (int depth : new int[] {10, 100})
        response(depth)
            .forEach(
                (style, rate) ->
                    System.out.printf(Locale.ROOT, "%d,%s,%.6f%n", depth, style, rate));
      return;
    }
    var river = spot("River", "Ks 7h 8c Ad 2s");
    if (args.length > 0 && args[0].equals("gap")) {
      river.settings = river.settings.deeper();
      System.out.println("iterations,nashconv_bb");
      for (var c : Coach.grade(river, "Call", 0).analysis().checkpoints())
        System.out.printf(Locale.ROOT, "%d,%.9f%n", c.iterations(), c.gap());
      return;
    }
    int repetitions = args.length == 0 ? 7 : Integer.parseInt(args[0]);
    var flop = spot("Flop", "Ks 7h 8c");
    var pre = new Settings("Drill", 6, "BTN", 100, 100, "GTO", "Preflop", "Unopened", "", "", 10);
    System.out.println("threads,fixture,run,milliseconds,checksum");
    time("flop-equity", () -> Arrays.hashCode(BoardEquity.compute(flop.board())), repetitions);
    time("flop-grade", () -> Coach.grade(flop, "Call", 0), repetitions);
    time("river-grade", () -> Coach.grade(river, "Call", 0), repetitions);
    time("chart", () -> TableStudies.compute(pre), repetitions);
  }
}
