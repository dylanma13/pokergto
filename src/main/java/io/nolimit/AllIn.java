package io.nolimit;

import java.util.*;

/**
 * Exact showdown evaluation when the only choices left are call and fold. Enumerate unordered
 * missing cards, since no further betting can occur.
 */
final class AllIn {
  record Result(GameSearch.Estimate estimate, double uniform) {}

  static boolean applies(Hand h) {
    if (h.live() != 2 && !(h.live() == 3 && h.round > 0)) return false;
    var actor = h.seats[h.turn];
    return h.owed(actor) > 0 && !h.canRaise(actor) && !new TreeState(h).step(0);
  }

  static Result solve(Hand h) {
    if (!applies(h)) throw new IllegalArgumentException("No closing call");
    int hero = h.turn;
    int[] hole = h.seats[hero].cards, board = h.board();
    var ranges = new Ranges(h, hero, hero == h.hero && h.settings.exploit());
    Equity equity;
    double ev;
    if (h.live() == 3) {
      var result = ThreeWay.count(hole, ranges);
      equity = result.equity();
      ev = result.callValue(h);
    } else {
      int villain = ranges.actors[0] == hero ? ranges.actors[1] : ranges.actors[0];
      equity = measure(hole, board, ranges.seats[villain]);
      var state = new TreeState(h);
      state.step(0);
      int[] ranks = new int[h.seats.length];
      ranks[hero] = 1;
      double win = state.payoff(hero, ranks, h.seats[hero].paid);
      ranks[villain] = 2;
      double lose = state.payoff(hero, ranks, h.seats[hero].paid);
      ev = lose + (win - lose) * equity.weighted();
    }
    int fixed = Ranges.pair(hole[0], hole[1]);
    var opponents =
        Arrays.stream(ranges.actors)
            .filter(i -> i != hero)
            .mapToObj(i -> ranges.seats[i].summarize(h.seats[i], fixed))
            .toList();
    double call = Math.abs(ev) < 1e-9 ? .5 : ev > 0 ? 1 : 0;
    var lines =
        List.of(new GameSearch.Line(-1, 1 - call, 0, 0, 0), new GameSearch.Line(0, call, ev, 0, 0));
    return new Result(
        new GameSearch.Estimate(
            lines, equity.weighted(), equity.count(), 0, 1, 1 << h.round, 0, opponents),
        equity.uniform());
  }

  record Equity(double weighted, double uniform, int count) {}

  static Equity measure(int[] hole, int[] board, Ranges.Distribution prior) {
    if (board.length == 0) return PreflopEquity.measure(hole, prior);
    if (board.length != 3) return partial(hole, board, prior, 0, 1).equity();
    Sum[] results = new Sum[8];
    SolverPool.each(
        results.length, i -> results[i] = partial(hole, board, prior, i, results.length));
    double won = 0, uniform = 0, total = 0;
    int count = 0;
    for (Sum s : results) {
      won += s.won;
      uniform += s.uniform;
      total += s.total;
      count += s.count;
    }
    return new Sum(won, uniform, total, count).equity();
  }

  record Sum(double won, double uniform, double total, int count) {
    Equity equity() {
      return new Equity(Math.clamp(won / total, 0, 1), uniform / count, count);
    }
  }

  private static Sum partial(
      int[] hole, int[] board, Ranges.Distribution prior, int start, int stride) {
    int[] runout = Arrays.copyOf(board, 5);
    int[] deck = Cards.remaining(hole, board);
    double total = 0, won = 0, uniform = 0;
    int count = 0;
    int missing = 5 - board.length;
    // For a fixed holding the same number of boards are available against
    // each compatible rival hand, so one global normalization suffices.
    for (int i = start; i < (missing == 0 ? 1 : deck.length); i += stride) {
      if (missing > 0) runout[board.length] = deck[i];
      for (int j = 0; j < (missing == 2 ? i : 1); j++) {
        if (missing == 2) runout[4] = deck[j];
        int score = Cards.score(hole[0], hole[1], runout);
        for (int a = 0; a < deck.length; a++) {
          if ((missing > 0 && a == i) || (missing == 2 && a == j)) continue;
          for (int b = 0; b < a; b++) {
            if ((missing > 0 && b == i) || (missing == 2 && b == j)) continue;
            double w = prior.weights[Ranges.pair(deck[a], deck[b])];
            double points = .5 + .5 * Integer.compare(score, Cards.score(deck[a], deck[b], runout));
            count++;
            total += w;
            won += points * w;
            uniform += points;
          }
        }
      }
    }

    return new Sum(won, uniform, total, count);
  }
}
