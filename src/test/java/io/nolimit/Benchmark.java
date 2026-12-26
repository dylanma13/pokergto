package io.nolimit;

import java.util.*;

/** Offline reproducible benchmarks, independent of Spring, the UI and private data. */
public class Benchmark {
  public static void main(String[] args) {
    Locale.setDefault(Locale.ROOT);
    if (args.length > 0 && args[0].equals("soak")) {
      soak(Integer.parseInt(args[1]));
      return;
    }
    System.out.println(
        "engine,case,budget,seed,latency_ms,states,value_bb,nashconv_bb,root_tv,dominant_move");
    for (String spot : List.of("Unopened", "Facing bet")) {
      var h =
          new Hand(
              new Settings(
                  "Drill", 2, "BB", 100, 100, "GTO", "River", spot, "9h Kh", "Ks 7h 8c Ad 2s", 10),
              8,
              .3,
              .3);
      new RiverCfr(h).solve(h.seats[h.hero].cards, 16);
      for (int t : new int[] {1, 8, 32, 128, 256, 512, 1024}) {
        long start = System.nanoTime();
        var r = new RiverCfr(h).solve(h.seats[h.hero].cards, t);
        System.out.printf(
            "river,%s,%d,0,%.3f,%d,%.8f,%.9f,,%d%n",
            spot,
            t,
            (System.nanoTime() - start) / 1e6,
            r.estimate().states(),
            r.value(),
            r.nashConv(),
            dominant(r.estimate()));
      }
    }
    for (int j = 0; j < 4; j++) {
      var h =
          new Hand(
              new Settings(
                  "Drill",
                  new int[] {6, 2, 3, 9}[j],
                  j == 0 ? "UTG" : "BTN",
                  100,
                  100,
                  "TAG",
                  Settings.STREETS[j],
                  j == 0 ? "Unopened" : "Facing bet",
                  "As Kh",
                  new String[] {"", "Ts Ah 3s", "2h 7s 6d 3h", "Qs 3s 3c 7s 4s"}[j],
                  10),
              43,
              .3,
              .3);
      for (int t : new int[] {2000, 12000, 64000})
        for (int q = 0; q < 5; q++) {
          long start = System.nanoTime();
          var s = new GameSearch(h, q);
          s.train(t);
          var r = s.evaluate(h.seats[h.hero].cards, t > 12000 ? 16000 : 4096, 0);
          double value = r.lines().stream().mapToDouble(l -> l.ev() * l.frequency()).sum();
          System.out.printf(
              "sampled,%s-%d,%d,%d,%.3f,%d,%.8f,,%.7f,%d%n",
              Settings.STREETS[j],
              h.live(),
              t,
              q,
              (System.nanoTime() - start) / 1e6,
              r.states(),
              value,
              r.drift(),
              dominant(r));
        }
    }
  }

  private static int dominant(GameSearch.Estimate r) {
    return Collections.max(r.lines(), Comparator.comparingDouble(GameSearch.Line::frequency))
        .action();
  }

  static void soak(int rounds) {
    var rng = new SplittableRandom(9157);
    long started = System.nanoTime();
    int decisions = 0;
    for (int t = 0; t < rounds; t++) {
      int n = rng.nextInt(2, 10);
      String mode = (t % 3 == 0) ? "Hand" : "Drill";
      var config =
          new Settings(
              mode,
              n,
              "Random",
              Settings.DEPTHS.get(rng.nextInt(Settings.DEPTHS.size())),
              0,
              "Mixed",
              "Random",
              List.of("Unopened", "Facing bet", "3-bet", "4-bet").get(rng.nextInt(4)),
              "",
              "",
              10,
              t % 5 == 0,
              false);
      Hand h = new Hand(config, 37453L * t, .33, .3);
      while (!h.done) {
        var hero = h.seats[h.hero];
        var model = new TreeState(h);
        if (model.due() != h.owed(hero)
            || h.canRaise(hero) != model.canRaise()
            || h.turn != h.hero
            || h.step > 300) throw new AssertionError("illegal move " + t + " " + h.log);
        int[] grid = model.rootActions();
        int action = grid[rng.nextInt(grid.length)];
        if (action > 0 && rng.nextBoolean())
          action = rng.nextInt(model.minTotal(), hero.stack + hero.street + 1);
        String move =
            action < 0
                ? "Fold"
                : action == 0
                    ? (model.due() == 0 ? "Check" : "Call")
                    : h.price > 0 ? "Raise" : "Bet";
        var report = Coach.grade(h, move, Math.max(action, 0));
        double mass = report.options().stream().mapToDouble(Coach.Option::frequency).sum();
        if (!Double.isFinite(mass)
            || Math.abs(mass - 1) > 1e-7
            || !Double.isFinite(report.loss())
            || report.loss() < 0
            || report.analysis().rangeEquity() > 1.00001
            || report.options().stream()
                .anyMatch(
                    o ->
                        o.frequency() < 0
                            || o.frequency() > 1.00001
                            || o.ev() < -hero.stack / 10. - .0001
                            || !Double.isFinite(o.ev())))
          throw new AssertionError(t + " " + report);
        decisions++;
        h.act(move, Math.max(action, 0));
        if (mode.equals("Drill")) break;
        h.advance();
      }
      if (h.showdown && Arrays.stream(h.seats).mapToInt(s -> s.initial - s.stack).sum() != 0)
        throw new AssertionError("chip balance at hand " + t);
      if ((t + 1) % 50 == 0 || t + 1 == rounds)
        System.out.printf(
            "hands=%d decisions=%d seconds=%.3f%n",
            t + 1, decisions, (System.nanoTime() - started) / 1e9);
    }
  }
}
