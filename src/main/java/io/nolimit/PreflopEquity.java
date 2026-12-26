package io.nolimit;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Exact all-in equities. The file holds one row per suit and seat isomorphism. Keep the full suit
 * information for specific ranges. Aggregate to the 169 starting classes only when every suit
 * assignment has the same weight.
 */
final class PreflopEquity {
  static final int BOARDS = 1_712_304, OPPONENTS = 1225, DEALS = BOARDS * OPPONENTS;
  private static final int MATCHUPS = 47_008;
  private static final int[] keys = new int[MATCHUPS], points = new int[MATCHUPS];
  private static final int[] split = new int[MATCHUPS];
  static final List<String> labels = List.copyOf(Ranges.representatives().keySet());
  static final int N = labels.size();
  static final int[] combos = new int[N];
  static final int[][] compatible = new int[N][N];
  static final double[][] share = new double[N][N];
  static final double[] random = new double[Ranges.PAIRS];
  private static final int[] group = new int[Ranges.PAIRS];

  private PreflopEquity() {}

  static {
    try (var in =
            Objects.requireNonNull(PreflopEquity.class.getResourceAsStream("/poker/heads-up.csv"));
        var reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.US_ASCII))) {
      if (!"matchup,wins,ties".equals(reader.readLine()))
        throw new IOException("Invalid matchup header");
      for (int i = 0; i < MATCHUPS; i++) {
        String row = reader.readLine();
        if (row == null) throw new IOException("Truncated matchup table");
        var fields = row.split(",");
        int key = Integer.parseInt(fields[0]),
            wins = Integer.parseInt(fields[1]),
            ties = Integer.parseInt(fields[2]);
        if (fields.length != 3
            || (i > 0 && key <= keys[i - 1])
            || wins < 0
            || ties < 0
            || (long) wins + ties > BOARDS)
          throw new IOException("Invalid matchup at row " + (i + 2));
        keys[i] = key;
        points[i] = 2 * wins + ties;
        split[i] = ties;
      }
      if (reader.readLine() != null) throw new IOException("Unexpected matchup data");
    } catch (IOException e) {
      throw new ExceptionInInitializerError(e);
    }
    for (int a = 1; a < 52; a++)
      for (int b = 0; b < a; b++) {
        int i = labels.indexOf(Cards.group(new int[] {a, b}));
        group[Ranges.pair(a, b)] = i;
        combos[i]++;
      }
    double[] means = new double[N];
    for (var hole : Ranges.representatives().values()) {
      int first = Ranges.pair(hole[0], hole[1]), i = group[first];
      int[] deck = Cards.remaining(hole);
      for (int a : deck)
        for (int b : deck)
          if (a > b) {
            int other = Ranges.pair(a, b), j = group[other];
            int score = points(first, other);
            compatible[i][j]++;
            share[i][j] += score;
            means[i] += score;
          }
      for (int j = 0; j < N; j++) share[i][j] /= 2. * BOARDS * compatible[i][j];
      means[i] /= 2. * DEALS;
    }
    for (int a = 1; a < 52; a++)
      for (int b = 0; b < a; b++) {
        int p = Ranges.pair(a, b);
        random[p] = means[group[p]];
      }
  }

  static int ties(int first, int other) {
    int key = Math.abs(MatchupKey.signed(first, other));
    return split[Arrays.binarySearch(keys, key)];
  }

  static int points(int first, int other) {
    int signed = MatchupKey.signed(first, other);
    int index = Arrays.binarySearch(keys, Math.abs(signed));
    if (index < 0) throw new IllegalStateException("Missing matchup " + signed);
    return signed > 0 ? points[index] : 2 * BOARDS - points[index];
  }

  static AllIn.Equity measure(int[] hole, Ranges.Distribution prior) {
    int first = Ranges.pair(hole[0], hole[1]);
    double total = 0, won = 0;
    long dead = Ranges.bits(first);
    for (int p : prior.legal) {
      if ((dead & Ranges.bits(p)) != 0) continue;
      double w = prior.weights[p];
      total += w;
      won += points(first, p) * w;
    }
    if (!(total > 0)) throw new IllegalArgumentException("No compatible hands in range");
    return new AllIn.Equity(won / (2. * BOARDS * total), random[first], DEALS);
  }
}
