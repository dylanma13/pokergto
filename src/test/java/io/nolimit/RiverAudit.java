package io.nolimit;

import java.util.*;

/** Compares regret discounting and average-strategy weighting on identical river trees. */
public final class RiverAudit {
  public static void main(String[] args) {
    int n = Integer.parseInt(args[0]);
    int iterations = Integer.parseInt(args[1]);
    long seed = Long.parseLong(args[2]);
    var test =
        args.length == 3
            ? List.of(RiverCfr.Schedule.values())
            : Arrays.stream(args).skip(3).map(RiverCfr.Schedule::valueOf).toList();
    var random = new SplittableRandom(seed);
    System.out.println(
        "id,board,hero,position,action,depth,iterations,schedule,states,gap_bb,value_bb,gap_in_pots");
    for (int i = 0; i < n; i++) {
      String action = i % 2 == 0 ? "Unopened" : "Facing bet";
      String seat = i % 4 < 2 ? "BB" : "BTN";
      int depth = new int[] {20, 50, 100, 200}[(i / 4) % 4];
      var h =
          new Hand(
              new Settings("Drill", 2, seat, depth, depth, "GTO", "River", action, "", "", 10),
              random.nextLong(),
              .30,
              .30);
      var hole = h.seats[h.hero].cards;
      for (var schedule : test) {
        var r = new RiverCfr(h, 0, schedule).solve(hole, iterations);
        System.out.printf(
            Locale.ROOT,
            "%d,%s,%s,%s,%s,%d,%d,%s,%d,%.10f,%.9f,%.10f%n",
            i,
            String.join("", Cards.names(h.board())),
            String.join("", Cards.names(hole)),
            seat,
            action,
            depth,
            iterations,
            schedule,
            r.estimate().states(),
            r.nashConv(),
            r.value(),
            r.nashConv() * 10 / h.pot());
      }
    }
  }
}
