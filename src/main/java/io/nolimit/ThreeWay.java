package io.nolimit;

import static io.nolimit.Ranges.*;

import java.util.Arrays;

/**
 * Exhaustive postflop showdown with two independently weighted rival ranges. Given a board,
 * classify each hand as behind, tied or ahead of the hero. For each first rival hand, subtract
 * combinations containing either of its cards from the second rival's three totals. This counts
 * every distinct assignment without a quadratic loop over two 990-combination ranges.
 */
final class ThreeWay {
  private static final int TIED = 1;
  private final double[] weight = new double[9];
  private final long[] uniform = new long[9];
  private final int left, right;

  private ThreeWay(int left, int right) {
    this.left = left;
    this.right = right;
  }

  static ThreeWay count(int[] hole, Ranges ranges) {
    int[] seats = Arrays.stream(ranges.actors).filter(i -> i != ranges.focus).toArray();
    if (seats.length != 2 || ranges.board.length < 3)
      throw new IllegalArgumentException("Expected three players after the flop");
    int[] deck = Cards.remaining(hole, ranges.board);
    int missing = 5 - ranges.board.length;
    int workers = missing == 2 ? 8 : 1;
    ThreeWay[] partial = new ThreeWay[workers];
    SolverPool.each(
        workers,
        w -> {
          var result = partial[w] = new ThreeWay(seats[0], seats[1]);
          int[] board = Arrays.copyOf(ranges.board, 5);
          var work = new BoardCounts();
          for (int a = w; a < (missing == 0 ? 1 : deck.length); a += workers) {
            if (missing > 0) board[ranges.board.length] = deck[a];
            for (int b = 0; b < (missing == 2 ? a : 1); b++) {
              if (missing == 2) board[4] = deck[b];
              result.addBoard(hole, ranges, board, work);
            }
          }
        });
    var sum = partial[0];
    for (int w = 1; w < workers; w++)
      for (int i = 0; i < 9; i++) {
        sum.weight[i] += partial[w].weight[i];
        sum.uniform[i] += partial[w].uniform[i];
      }
    return sum;
  }

  private static final class BoardCounts {
    final int[] legal = new int[990], relative = new int[990];
    // Index 52 holds the total. Each other index counts hands with that card.
    final double[] mass = new double[3 * 53];
    final int[] count = new int[3 * 53];

    void clear() {
      Arrays.fill(mass, 0);
      Arrays.fill(count, 0);
    }

    void include(int index, double value) {
      mass[index] += value;
      count[index]++;
    }
  }

  private void addBoard(int[] hole, Ranges ranges, int[] board, BoardCounts work) {
    long dead = mask(board) | mask(hole);
    int strength = Cards.score(hole[0], hole[1], board);
    var first = ranges.seats[left];
    var second = ranges.seats[right];
    work.clear();
    int n = 0;
    for (int p : second.legal) {
      if ((bits(p) & dead) != 0) continue;
      int a = p / 52, b = p % 52;
      int outcome = TIED + Integer.compare(Cards.score(a, b, board), strength);
      work.legal[n] = p;
      work.relative[n++] = outcome;
      work.include(outcome * 53 + 52, second.weights[p]);
      work.include(outcome * 53 + a, second.weights[p]);
      work.include(outcome * 53 + b, second.weights[p]);
    }
    for (int i = 0; i < n; i++) {
      int p = work.legal[i], a = p / 52, b = p % 52, x = work.relative[i];
      for (int y = 0; y < 3; y++) {
        int base = y * 53;
        int count =
            work.count[base + 52] - work.count[base + a] - work.count[base + b] + (x == y ? 1 : 0);
        if (count == 0) continue;
        double mass =
            work.mass[base + 52]
                - work.mass[base + a]
                - work.mass[base + b]
                + (x == y ? second.weights[p] : 0);
        weight[x * 3 + y] += first.weights[p] * mass;
        uniform[x * 3 + y] += count;
      }
    }
  }

  AllIn.Equity equity() {
    double total = 0, won = 0, all = 0;
    int count = 0;
    for (int i = 0; i < 9; i++) {
      int x = i / 3, y = i % 3;
      double share = x > TIED || y > TIED ? 0 : 1. / (1 + x + y);
      total += weight[i];
      won += weight[i] * share;
      all += uniform[i] * share;
      count += Math.toIntExact(uniform[i]);
    }
    return new AllIn.Equity(won / total, all / count, count);
  }

  double callValue(Hand h) {
    var state = new TreeState(h);
    if (state.step(0)) throw new IllegalArgumentException("Betting remains open");
    int[] scores = new int[h.seats.length];
    scores[h.turn] = TIED;
    double ev = 0, total = 0;
    for (int i = 0; i < 9; i++) {
      scores[left] = i / 3;
      scores[right] = i % 3;
      total += weight[i];
      ev += weight[i] * state.payoff(h.turn, scores, h.seats[h.turn].paid);
    }
    return ev / total;
  }
}
