package io.nolimit;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * Offline exact two-hand runout enumeration. Output factors out suit relabeling and seat order.
 * Supply a working directory and a worker count. Finished chunks survive an interrupted run.
 */
public final class PreflopGenerator {
  static final int BOARDS = 1_712_304; // C(48,5)
  private static final int CHUNK = 100;

  static int[] keys() {
    TreeSet<Integer> keys = new TreeSet<>();
    // Each hero class has a representative. Enumerating all opposing cards preserves
    // the distinction between sharing a suit with the hero and using a fresh suit.
    for (int[] hole : Ranges.representatives().values()) {
      int first = Ranges.pair(hole[0], hole[1]);
      int[] available = Cards.remaining(hole);
      for (int a : available)
        for (int b : available)
          if (a > b) keys.add(Math.abs(MatchupKey.signed(first, Ranges.pair(a, b))));
    }
    return keys.stream().mapToInt(Integer::intValue).toArray();
  }

  static String enumerate(int key) {
    int first = key / Ranges.PAIRS, second = key % Ranges.PAIRS;
    int a = first / 52, b = first % 52, c = second / 52, d = second % 52;
    int[] deck = Cards.remaining(new int[] {a, b, c, d});
    int[] board = new int[5];
    int wins = 0, ties = 0, losses = 0;
    for (int i = 4; i < 48; i++) {
      board[0] = deck[i];
      for (int j = 3; j < i; j++) {
        board[1] = deck[j];
        for (int k = 2; k < j; k++) {
          board[2] = deck[k];
          for (int l = 1; l < k; l++) {
            board[3] = deck[l];
            for (int m = 0; m < l; m++) {
              board[4] = deck[m];
              int value = Cards.score(a, b, board) - Cards.score(c, d, board);
              if (value > 0) wins++;
              else if (value == 0) ties++;
              else losses++;
            }
          }
        }
      }
    }
    if (wins + ties + losses != BOARDS) throw new AssertionError("Runout count");
    return key + "," + wins + "," + ties;
  }

  public static void main(String[] args) throws Exception {
    var directory = Files.createDirectories(Path.of(args[0]));
    int workers = Integer.parseInt(args[1]);
    int[] keys = keys();
    int chunks = (keys.length + CHUNK - 1) / CHUNK;
    System.out.printf(
        "%d matchups in %d chunks of %d, %d boards per matchup%n",
        keys.length, chunks, CHUNK, BOARDS);
    int from = args.length > 2 ? Integer.parseInt(args[2]) : 0;
    int to = args.length > 3 ? Math.min(chunks, Integer.parseInt(args[3])) : chunks;
    try (var pool = Executors.newFixedThreadPool(workers)) {
      List<Future<?>> tasks = new ArrayList<>();
      for (int i = from; i < to; i++) {
        int index = i;
        var file = directory.resolve("chunk-" + index + ".csv");
        if (Files.exists(file)) continue;
        tasks.add(
            pool.submit(
                () -> {
                  long begin = System.nanoTime();
                  List<String> rows = new ArrayList<>();
                  for (int p = index * CHUNK; p < Math.min((index + 1) * CHUNK, keys.length); p++)
                    rows.add(enumerate(keys[p]));
                  var temp = Files.createTempFile(directory, "chunk-", ".tmp");
                  Files.write(temp, rows);
                  Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE);
                  System.out.printf(
                      Locale.ROOT,
                      "%s chunk=%d rows=%d elapsed=%.3fs%n",
                      java.time.Instant.now(),
                      index,
                      rows.size(),
                      (System.nanoTime() - begin) / 1e9);
                  return null;
                }));
      }
      for (var task : tasks) task.get();
    }
    if (from != 0 || to != chunks) return;
    try (var out = Files.newBufferedWriter(directory.resolve("heads-up.csv"))) {
      out.write("matchup,wins,ties\n");
      int p = 0;
      for (int i = 0; i < chunks; i++) {
        for (var row : Files.readAllLines(directory.resolve("chunk-" + i + ".csv"))) {
          if (!row.startsWith(keys[p++] + ",")) throw new AssertionError("Unexpected matchup");
          out.write(row);
          out.write('\n');
        }
      }
      if (p != keys.length) throw new AssertionError("Missing data");
    }
  }
}
