package io.nolimit;

import java.util.*;

/** Cross-check the grouped exact integration against ungrouped sampled action paths. */
public final class FlopAudit {
  public static void main(String[] args) {
    int cases = Integer.parseInt(args[0]), samples = Integer.parseInt(args[1]);
    SplittableRandom rng = new SplittableRandom(Long.parseLong(args[2]));
    System.out.println(
        "id,board,hole,position,action,depth,model,move,frequency,exact,sample,stderr,exact_fold,sampled_fold");
    for (int i = 0; i < cases; i++) {
      int depth = new int[] {10, 30, 100, 200}[i / 4 % 4];
      String seat = i % 2 == 0 ? "BB" : "BTN", spot = i % 4 < 2 ? "Unopened" : "Facing bet";
      String style = List.of("GTO", "Nit", "GTO", "Calling station").get(i / 16 % 4);
      var settings =
          new Settings(
              "Drill",
              2,
              seat,
              depth,
              depth,
              style,
              "Flop",
              spot,
              "",
              "",
              10,
              !style.equals("GTO"),
              true);
      var h = new Hand(settings, rng.nextLong(), .30, .30);
      var hole = h.seats[h.hero].cards;
      var lanes = GameSearch.parallel(h, 0, 96000);
      var exact = GameSearch.enumerateFlop(lanes, hole);
      var mc = lanes[0].evaluate(hole, samples, 0);
      for (int j = 0; j < exact.lines().size(); j++) {
        var a = exact.lines().get(j);
        var b = mc.lines().get(j);
        if (a.action() != b.action()) throw new AssertionError("Unmatched actions");
        System.out.printf(
            Locale.ROOT,
            "%d,%s,%s,%s,%s,%d,%s,%d,%.8f,%.8f,%.8f,%.8f,%.8f,%.8f%n",
            i,
            String.join("", Cards.names(h.board())),
            String.join("", Cards.names(hole)),
            seat,
            spot,
            depth,
            style,
            a.action(),
            a.frequency(),
            a.ev(),
            b.ev(),
            b.stderr(),
            a.foldThrough(),
            b.foldThrough());
      }
    }
  }
}
