package io.nolimit;

import java.util.*;

public final class PushAudit {
  public static void main(String[] args) {
    System.out.println("depth,iterations,gap,jam,call,btnAA,bbAA,ms");
    for (int depth : PushFold.DEPTHS) {
      long start = System.nanoTime();
      double[] freq = new double[2];
      double[] ev = new double[2];
      TableStudies.Chart c = null;
      for (int k = 0; k < 2; k++) {
        c =
            TableStudies.compute(
                new Settings(
                    "Drill",
                    2,
                    k == 0 ? "BTN" : "BB",
                    depth,
                    depth,
                    "GTO",
                    "Preflop",
                    "Shove or fold",
                    "As Ad",
                    "",
                    10));
        int j = 0;
        for (var cell : c.cells().values()) {
          freq[k] += (1 - cell.fold()) * PreflopEquity.combos[j++] / 1326;
          if (cell.equity() < 0 || cell.equity() > 1 || !Double.isFinite(cell.equity()))
            throw new AssertionError();
        }
        ev[k] = c.cells().get("AA").options().getLast().ev();
      }
      System.out.printf(
          Locale.ROOT,
          "%d,%d,%.9g,%.6f,%.6f,%.6f,%.6f,%.1f%n",
          depth,
          c.iterations(),
          c.gap(),
          freq[0],
          freq[1],
          ev[0],
          ev[1],
          (System.nanoTime() - start) / 1e6);
    }
  }
}
