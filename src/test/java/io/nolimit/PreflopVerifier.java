package io.nolimit;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * Independent offline audit of the exact heads-up table. Uses a rank histogram, ascending deck, a
 * different suit labeling, reversed seat order and a base-15 hand ranking. No calls into the
 * production evaluator or matchup canonicalizer.
 */
public final class PreflopVerifier {
  private final int[] ranks = new int[15];
  private final int[] left = new int[13 * 13 * 13 * 13 * 13], right = new int[left.length];
  private final int[] flushScore = new int[1 << 13];
  private final int[] straight = new int[1 << 13], high = new int[1 << 13];

  PreflopVerifier() {
    for (int mask = 0; mask < straight.length; mask++) {
      int run = (mask & 4096) != 0 ? 1 : 0;
      for (int r = 2; r <= 14; r++) {
        if ((mask & (1 << (r - 2))) != 0) {
          run++;
          if (run >= 5) straight[mask] = r;
        } else run = 0;
      }
      int left = 5;
      for (int r = 14; r >= 2 && left > 0; r--)
        if ((mask & (1 << (r - 2))) != 0) {
          high[mask] = high[mask] * 15 + r;
          left--;
        }
      if (Integer.bitCount(mask) >= 5)
        flushScore[mask] =
            straight[mask] != 0 ? 8_000_000 + straight[mask] : 5_000_000 + high[mask];
    }
  }

  private void add(int card) {
    ranks[card / 4 + 2]++;
  }

  private void remove(int card) {
    ranks[card / 4 + 2]--;
  }

  // In seven cards a flush cannot coexist with a full house or quads.
  // Compare rank-only hands once per five-rank pattern. Check suits separately.
  private int strength() {
    int four = 0, three = 0, firstPair = 0, secondPair = 0, mask = 0;
    for (int r = 14; r >= 2; r--) {
      int copies = ranks[r];
      if (copies == 0) continue;
      mask |= 1 << (r - 2);
      if (copies == 4) four = r;
      if (copies >= 3 && three == 0) three = r;
      else if (copies >= 2) {
        if (firstPair == 0) firstPair = r;
        else if (secondPair == 0) secondPair = r;
      }
    }
    if (four != 0) return 7_000_000 + 15 * four + kickers(four, 0, 1);
    if (three != 0 && firstPair != 0) return 6_000_000 + 15 * three + firstPair;
    if (straight[mask] != 0) return 4_000_000 + straight[mask];
    if (three != 0) return 3_000_000 + 225 * three + kickers(three, 0, 2);
    if (secondPair != 0)
      return 2_000_000 + 225 * firstPair + 15 * secondPair + kickers(firstPair, secondPair, 1);
    if (firstPair != 0) return 1_000_000 + 3375 * firstPair + kickers(firstPair, 0, 3);
    return high[mask];
  }

  private int kickers(int exclude, int other, int count) {
    int value = 0;
    for (int r = 14; count > 0; r--)
      if (ranks[r] > 0 && r != exclude && r != other) {
        value = value * 15 + r;
        count--;
      }
    return value;
  }

  private int evaluate(int a, int b) {
    add(a);
    add(b);
    int score = strength();
    remove(a);
    remove(b);
    return score;
  }

  void verify(String line) {
    String[] cells = line.split(",");
    int key = Integer.parseInt(cells[0]);
    int first = key / 2704, second = key % 2704;
    int a = (second / 52) ^ 3, b = (second % 52) ^ 3, c = (first / 52) ^ 3, d = (first % 52) ^ 3;
    int[] deck = new int[48];
    long[] masks = new long[52];
    int n = 0;
    for (int card = 0; card < 52; card++) {
      masks[card] = 1L << (card / 4 + 13 * (card % 4));
      if (card != a && card != b && card != c && card != d) deck[n++] = card;
    }
    Arrays.fill(left, 0);
    long leftSuits = masks[a] | masks[b], rightSuits = masks[c] | masks[d];
    int wins = 0, losses = 0, ties = 0;
    for (int i = 0; i < 44; i++) {
      add(deck[i]);
      int r1 = deck[i] / 4;
      for (int j = i + 1; j < 45; j++) {
        add(deck[j]);
        int r2 = r1 * 13 + deck[j] / 4;
        for (int k = j + 1; k < 46; k++) {
          add(deck[k]);
          int r3 = r2 * 13 + deck[k] / 4;
          for (int l = k + 1; l < 47; l++) {
            add(deck[l]);
            int r4 = r3 * 13 + deck[l] / 4;
            long prefix = masks[deck[i]] | masks[deck[j]] | masks[deck[k]] | masks[deck[l]];
            for (int m = l + 1; m < 48; m++) {
              int index = r4 * 13 + deck[m] / 4;
              if (left[index] == 0) {
                add(deck[m]);
                left[index] = evaluate(a, b);
                right[index] = evaluate(c, d);
                remove(deck[m]);
              }
              long board = prefix | masks[deck[m]];
              int x = left[index], y = right[index];
              for (int shift = 0; shift < 52; shift += 13) {
                int suit = (int) (board >>> shift) & 8191;
                if (Integer.bitCount(suit) >= 3) {
                  x = Math.max(x, flushScore[suit | ((int) (leftSuits >>> shift) & 8191)]);
                  y = Math.max(y, flushScore[suit | ((int) (rightSuits >>> shift) & 8191)]);
                  break; // Only one suit can occur three times in five cards.
                }
              }
              if (x == y) ties++;
              else if (x > y) wins++;
              else losses++;
            }
            remove(deck[l]);
          }
          remove(deck[k]);
        }
        remove(deck[j]);
      }
      remove(deck[i]);
    }
    if (wins + losses + ties != 1_712_304
        || losses != Integer.parseInt(cells[1])
        || ties != Integer.parseInt(cells[2]))
      throw new AssertionError(
          "Disagreement at " + line + " vs " + losses + " wins and " + ties + " ties");
  }

  public static void main(String[] args) throws Exception {
    var rows = Files.readAllLines(Path.of(args[0]));
    if (rows.getFirst().startsWith("matchup,")) rows.removeFirst();
    int workers = Integer.parseInt(args[1]);
    int from = args.length > 2 ? Integer.parseInt(args[2]) : 0;
    int to = args.length > 3 ? Math.min(rows.size(), Integer.parseInt(args[3])) : rows.size();
    long begin = System.nanoTime();
    try (var pool = Executors.newFixedThreadPool(workers)) {
      List<Future<?>> tasks = new ArrayList<>();
      for (int worker = 0; worker < workers; worker++) {
        int offset = worker;
        tasks.add(
            pool.submit(
                () -> {
                  var verifier = new PreflopVerifier();
                  for (int i = from + offset; i < to; i += workers) verifier.verify(rows.get(i));
                }));
      }
      for (var task : tasks) task.get();
    }
    System.out.printf(
        Locale.ROOT,
        "%s rows=%d boards=%d elapsed=%.3fs%n",
        args[0],
        to - from,
        1_712_304L * (to - from),
        (System.nanoTime() - begin) / 1e9);
  }
}
