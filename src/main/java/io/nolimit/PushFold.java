package io.nolimit;

import static io.nolimit.PreflopEquity.*;
import static java.lang.Math.*;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Heads-up chip EV at equal stacks. The small blind can fold or jam. After a jam the big blind can
 * fold or call. Folding at either decision is worth zero additional chips. All utilities below are
 * in big blinds.
 */
final class PushFold {
  static final List<Integer> DEPTHS = List.of(2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 15, 20, 25, 30);
  private static final Map<Integer, PushFold> games = new ConcurrentHashMap<>();
  private static final double TARGET = .000005;
  private final int depth;
  private final double[][] callGain = new double[N][N];
  private final double[][] calledDelta = new double[N][N];
  private final List<Snapshot> trace = new ArrayList<>();
  private Snapshot best;

  static PushFold at(int depth) {
    if (!DEPTHS.contains(depth))
      throw new IllegalArgumentException("Choose a supported short stack.");
    return games.computeIfAbsent(depth, PushFold::new);
  }

  private record Snapshot(int iterations, double[] jam, double[] call, double gap) {}

  // Each class is reached with its own chance weight. Neither player has
  // an earlier decision, so average strategy needs no own-reach correction.
  private static final class Player {
    final double[] play = new double[N],
        foldRegret = new double[N],
        activeRegret = new double[N],
        total = new double[N];
    double weight;

    Player() {
      Arrays.fill(play, .5);
    }

    void update(double[] advantage, int t) {
      double w = (double) t * t;
      weight += w;
      for (int i = 0; i < N; i++) {
        double p = play[i], u = advantage[i];
        total[i] += w * p;
        double fold = foldRegret[i] = max(0, foldRegret[i] - p * u);
        double active = activeRegret[i] = max(0, activeRegret[i] + (1 - p) * u);
        play[i] = fold + active == 0 ? .5 : active / (fold + active);
      }
    }

    double[] mean() {
      double[] a = total.clone();
      for (int i = 0; i < N; i++) a[i] /= weight;
      return a;
    }
  }

  private PushFold(int depth) {
    this.depth = depth;
    for (int i = 0; i < N; i++)
      for (int j = 0; j < N; j++) {
        double chance = compatible[i][j] / (double) OPPONENTS;
        double returned = 2 * depth * share[i][j];
        callGain[i][j] = chance * (returned - (depth - 1));
        calledDelta[i][j] = chance * (returned - (depth - .5) - 1.5);
      }

    Player button = new Player(), blind = new Player();
    double[] value = new double[N];
    for (int t = 1; t <= 4096; t++) {
      advantages(blind.play, true, value);
      button.update(value, t);
      advantages(button.play, false, value);
      blind.update(value, t);
      if (t >= 16 && (t & (t - 1)) == 0) {
        double[] jam = button.mean(), call = blind.mean();
        double gap = deviation(jam, call, true) + deviation(call, jam, false);
        Snapshot sample = new Snapshot(t, jam, call, gap);
        trace.add(sample);
        if (best == null || gap < best.gap) best = sample;
        if (gap < TARGET) break;
      }
    }
  }

  // For the button, 1.5 BB is available when the blind folds. On a call
  // the two incremental utilities sum to the same 1.5 BB. For the blind
  // include the probability of facing a jam in the counterfactual values.
  private void advantages(double[] rival, boolean button, double[] out) {
    for (int i = 0; i < N; i++) {
      double sum = button ? 1.5 : 0;
      double[] row = button ? calledDelta[i] : callGain[i];
      for (int j = 0; j < N; j++) sum += row[j] * rival[j];
      out[i] = sum;
    }
  }

  private static double reach(int i, double[] rival) {
    double mass = 0;
    for (int j = 0; j < N; j++) mass += compatible[i][j] * rival[j];
    return mass / OPPONENTS;
  }

  private double deviation(double[] own, double[] rival, boolean button) {
    double[] gain = new double[N];
    advantages(rival, button, gain);
    double sum = 0;
    for (int i = 0; i < N; i++) sum += combos[i] * (max(0, gain[i]) - own[i] * gain[i]);
    return sum / 1326.;
  }

  private GameSearch.Estimate estimate(int i, boolean button) {
    double[] rival = button ? best.call : best.jam;
    double freq = button ? best.jam[i] : best.call[i];
    double faced = reach(i, rival), won = 0;
    for (int j = 0; j < N; j++) won += share[i][j] * compatible[i][j] * rival[j];
    double equity = won / (OPPONENTS * faced);
    double showdownEv = 2 * depth * equity - (depth - (button ? .5 : 1));
    double folds = button ? 1 - faced : 0;
    double ev = button ? folds * 1.5 + faced * showdownEv : showdownEv;
    var actions =
        List.of(
            new GameSearch.Line(-1, 1 - freq, 0, 0, 0),
            new GameSearch.Line(button ? 10 * depth : 0, freq, ev, 0, folds));
    return new GameSearch.Estimate(actions, equity, DEALS, best.iterations, 2 * N, 1, 0, List.of());
  }

  StrategyEngine.Solution solve(Hand h) {
    var hole = h.seats[h.hero].cards;
    boolean button = h.hero == 0;
    int i = labels.indexOf(Cards.group(hole));
    var path =
        trace.stream()
            .filter(s -> s.iterations <= best.iterations)
            .map(
                s -> {
                  double active = button ? s.jam[i] : s.call[i];
                  return new GameSearch.Checkpoint(
                      s.iterations, 1 - active, button ? 0 : active, button ? active : 0, s.gap);
                })
            .toList();
    return new StrategyEngine.Solution(
        "Shove or fold",
        estimate(i, button),
        random[Ranges.pair(hole[0], hole[1])],
        DEALS,
        true,
        true,
        best.gap,
        path);
  }

  TableStudies.Chart chart(Hand h) {
    var cells = new LinkedHashMap<String, TableStudies.Cell>();
    boolean button = h.hero == 0;
    for (int i = 0; i < N; i++) {
      var e = estimate(i, button);
      var options = e.lines().stream().map(l -> Coach.option(h, l)).toList();
      double p = options.get(1).frequency();
      cells.put(
          labels.get(i),
          new TableStudies.Cell(e.equity(), 1 - p, button ? 0 : p, button ? p : 0, options));
    }
    return new TableStudies.Chart(
        2, best.iterations, DEALS, h.owed(h.seats[h.hero]), h.pot(), cells, best.gap);
  }
}
