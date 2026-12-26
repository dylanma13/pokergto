package io.nolimit;

import java.util.Arrays;

/**
 * All postflop hole pairs vs a uniform opponent. Each completed board is sorted once. Counting
 * lower ranks and ties with per-card exclusions avoids a quadratic matchup loop.
 */
final class BoardEquity {
  private final double[] points = new double[Ranges.PAIRS];
  private final long[] order = new long[1081];
  private final int[] lower = new int[52], tie = new int[52];
  private final int[] board;
  private final int[] deck;

  private BoardEquity(int[] visible) {
    deck = Cards.remaining(visible);
    board = Arrays.copyOf(visible, 5);
  }

  static double[] compute(int[] visible) {
    var calc = new BoardEquity(visible);
    int completions;
    switch (visible.length) {
      case 5 -> {
        calc.sweep();
        completions = 1;
      }
      case 4 -> {
        for (int card : calc.deck) {
          calc.board[4] = card;
          calc.sweep();
        }
        completions = 46;
      }
      case 3 -> {
        BoardEquity[] parts = new BoardEquity[8];
        SolverPool.each(
            parts.length,
            lane -> {
              BoardEquity part = parts[lane] = new BoardEquity(visible);
              for (int i = 1 + lane; i < part.deck.length; i += parts.length) {
                part.board[3] = part.deck[i];
                for (int j = 0; j < i; j++) {
                  part.board[4] = part.deck[j];
                  part.sweep();
                }
              }
            });
        for (var part : parts)
          for (int i = 0; i < calc.points.length; i++) calc.points[i] += part.points[i];
        completions = 1081;
      }
      default -> throw new IllegalArgumentException("Expected a flop, turn or river.");
    }
    // 990 compatible rivals per complete board, with two points for a win and one for a tie.
    for (int p = 0; p < calc.points.length; p++) calc.points[p] /= 1980. * completions;
    return calc.points;
  }

  private void sweep() {
    int size = 0;
    for (int a : deck) {
      if (a == board[3] || a == board[4]) continue;
      for (int b : deck) {
        if (b >= a) break;
        if (b == board[3] || b == board[4]) continue;
        order[size++] = ((long) Cards.score(a, b, board) << 12) | Ranges.pair(a, b);
      }
    }
    Arrays.sort(order);
    Arrays.fill(lower, 0);
    for (int i = 0; i < size; ) {
      int end = i;
      while (end < size && order[end] >> 12 == order[i] >> 12) {
        int p = (int) (order[end++] & 4095);
        tie[p / 52]++;
        tie[p % 52]++;
      }
      for (int j = i; j < end; j++) {
        int p = (int) (order[j] & 4095), a = p / 52, b = p % 52;
        int wins = i - lower[a] - lower[b];
        int splits = end - i - tie[a] - tie[b] + 1;
        points[p] += 2 * wins + splits;
      }
      for (int j = i; j < end; j++) {
        int p = (int) (order[j] & 4095), a = p / 52, b = p % 52;
        lower[a]++;
        lower[b]++;
        tie[a] = tie[b] = 0;
      }
      i = end;
    }
  }
}
