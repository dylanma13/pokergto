package io.nolimit;

import static java.lang.Math.*;

import java.util.*;

/**
 * Alternating CFR+ for a two-player river. All 1,081 hands per side are represented separately.
 * Rank sweeps remove both blockers and pay half for ties, reducing each terminal from quadratic to
 * linear time.
 */
final class RiverCfr {
  enum Pass {
    TRAIN,
    AVERAGE,
    BEST_RESPONSE
  }

  record Result(GameSearch.Estimate estimate, double nashConv, double value, int leaves) {}

  private final int[] pairs, groups;
  private final int count, hero, villain;
  private final double[][] priors;
  private final Ranges distribution;
  private final Node root;
  final List<GameSearch.Checkpoint> trace = new ArrayList<>();

  private static final class Scratch {
    int generation;
    private final double[] cardMass = new double[52], lower = new double[52], tie = new double[52];
    private final int[] marks = new int[52];
  }

  private final Scratch scratch = new Scratch();
  private final Scratch[] workers;
  private int leaves, infos;

  private final double normalizer;
  private final String position, profile;

  enum Schedule {
    LINEAR(0, 1),
    QUADRATIC(0, 2),
    DISCOUNTED(1.5, 2),
    FAST_DECAY(1, 2),
    CUBIC(1.5, 3);
    final double alpha;
    final int power;

    Schedule(double alpha, int power) {
      this.alpha = alpha;
      this.power = power;
    }

    double discount(int t) {
      if (alpha == 0) return 1;
      double past = pow(t - 1, alpha);
      return past / (1 + past);
    }
  }

  private final Schedule schedule;
  private double averageWeight, discount;

  private final class Node {
    final int actor;
    final int[] actions;
    final Node[] children;
    final double[][] regret, sum;
    double[][] policy, current, best;
    final double[] value = new double[count], reach = new double[count];
    double win, loss;

    Node(TreeState state, boolean first, boolean terminal) {
      if (terminal) {
        actor = -1;
        int[] scores = new int[state.n];
        scores[hero] = 1;
        win = state.payoff(hero, scores, initial);
        scores[villain] = 2;
        loss = state.payoff(hero, scores, initial);
        actions = null;
        children = null;
        regret = policy = sum = null;
        leaves++;
        return;
      }
      actor = state.turn == hero ? 0 : 1;
      if (first) {
        int[] original = state.rootActions();
        if (extra > 0 && Arrays.binarySearch(original, extra) < 0) {
          actions = Arrays.copyOf(original, original.length + 1);
          actions[original.length] = extra;
        } else actions = original;
      } else if (state.price == 0) {
        // After a check the other player gets the same opening size grid.
        actions = state.rootActions();
      } else {
        int raise = state.continuationTarget();
        if (raise == 0) actions = new int[] {-1, 0};
        else {
          int potAfterCall = state.pot + state.due();
          int large =
              state.maxTotal() - state.price <= 3 * potAfterCall
                  ? state.maxTotal()
                  : min(state.maxTotal(), state.price + (int) round(1.25 * potAfterCall));
          actions = large > raise ? new int[] {-1, 0, raise, large} : new int[] {-1, 0, raise};
        }
      }
      infos += count;
      int n = actions.length;
      regret = new double[n][count];
      policy = new double[n][count];
      sum = new double[n][count];
      children = new Node[n];
      for (int a = 0; a < n; a++) {
        Arrays.fill(policy[a], 1. / n);
        TreeState next = new TreeState(state);
        next.copy(state);
        boolean more = next.step(actions[a]);
        children[a] = new Node(next, false, !more);
      }
    }

    void checkpoint(boolean improved, boolean finish) {
      if (actor < 0) return;
      if (improved) best = policy;
      policy = finish ? best : current;
      current = null;
      for (Node child : children) child.checkpoint(improved, finish);
    }

    void freeze() {
      if (actor < 0) return;
      current = policy;
      policy = new double[actions.length][count];
      for (int a = 0; a < actions.length; a++) System.arraycopy(current[a], 0, policy[a], 0, count);
      for (int i = 0; i < count; i++) {
        double mass = 0;
        for (double[] x : sum) mass += x[i];
        if (mass > 0) for (int a = 0; a < actions.length; a++) policy[a][i] = sum[a][i] / mass;
      }
      for (Node n : children) n.freeze();
    }
  }

  private final int initial, extra;

  RiverCfr(Hand hand) {
    this(hand, 0);
  }

  RiverCfr(Hand hand, int extra) {

    this(hand, extra, Schedule.CUBIC);
  }

  RiverCfr(Hand hand, int extra, Schedule schedule) {
    this.schedule = schedule;
    this.extra = extra;
    if (hand.live() != 2 || hand.round != 3)
      throw new IllegalArgumentException("Requires a heads-up river.");
    hero = hand.turn;
    initial = hand.seats[hero].paid;
    distribution = new Ranges(hand, hero, false);
    villain = distribution.actors[0] == hero ? distribution.actors[1] : distribution.actors[0];
    position = hand.seats[villain].pos;
    profile = hand.seats[villain].profile;
    count = distribution.seats[hero].legal.length;
    long[] ordered = new long[count];
    for (int i = 0; i < count; i++) {
      int p = distribution.seats[hero].legal[i];
      ordered[i] = ((long) Cards.score(p / 52, p % 52, distribution.board) << 12) | p;
    }
    Arrays.sort(ordered);
    pairs = new int[count];
    groups = new int[count];
    priors = new double[2][count];
    for (int i = 0; i < count; i++) {
      pairs[i] = (int) (ordered[i] & 4095);
      var left = distribution.seats[hero];
      var right = distribution.seats[villain];
      priors[0][i] = left.weights[pairs[i]] / left.sum;
      priors[1][i] = right.weights[pairs[i]] / right.sum;
    }
    for (int i = 0; i < count; ) {
      int j = i + 1;
      while (j < count && ordered[j] >> 12 == ordered[i] >> 12) j++;
      groups[i] = j;
      i = j;
    }
    root = new Node(new TreeState(hand), true, false);
    workers = new Scratch[root.children.length];
    Arrays.setAll(workers, i -> new Scratch());
    double[] available = new double[count];
    sweep(priors[1], available, 1, 1);
    normalizer = dot(priors[0], available);
  }

  static double dot(double[] a, double[] b) {
    double result = 0;
    for (int i = 0; i < a.length; i++) result += a[i] * b[i];
    return result;
  }

  // Weighted payoff vs every compatible opposing hand, from the target's perspective.
  private void sweep(double[] w, double[] out, double won, double lost) {
    sweep(w, out, won, lost, scratch);
  }

  private void sweep(double[] w, double[] out, double won, double lost, Scratch buffer) {
    double[] cardMass = buffer.cardMass, lower = buffer.lower, tie = buffer.tie;
    int[] marks = buffer.marks;
    Arrays.fill(cardMass, 0);
    double total = 0;
    for (int i = 0; i < count; i++) {
      int p = pairs[i];
      total += w[i];
      cardMass[p / 52] += w[i];
      cardMass[p % 52] += w[i];
    }
    if (won == lost) {
      for (int i = 0; i < count; i++) {
        int p = pairs[i];
        out[i] = (total - cardMass[p / 52] - cardMass[p % 52] + w[i]) * won;
      }
      return;
    }
    double below = 0;
    Arrays.fill(lower, 0);
    for (int i = 0; i < count; ) {
      int end = groups[i];
      double tied = 0;
      int generation = ++buffer.generation;
      for (int j = i; j < end; j++) {
        int x = pairs[j] / 52, y = pairs[j] % 52;
        if (marks[x] != generation) {
          tie[x] = 0;
          marks[x] = generation;
        }
        if (marks[y] != generation) {
          tie[y] = 0;
          marks[y] = generation;
        }
        tie[x] += w[j];
        tie[y] += w[j];
        tied += w[j];
      }
      for (int j = i; j < end; j++) {
        int x = pairs[j] / 52, y = pairs[j] % 52;
        double legal = total - cardMass[x] - cardMass[y] + w[j];
        double share = below - lower[x] - lower[y] + .5 * (tied - tie[x] - tie[y] + w[j]);
        out[j] = legal * lost + share * (won - lost);
      }
      for (int j = i; j < end; j++) {
        lower[pairs[j] / 52] += w[j];
        lower[pairs[j] % 52] += w[j];
      }
      below += tied;
      i = end;
    }
  }

  private void traverse(Node n, int target, double[] own, double[] opp, Pass pass) {
    traverse(n, target, own, opp, pass, scratch);
  }

  private void descend(
      Node n, int a, int target, double[] own, double[] opp, Pass pass, Scratch buffer) {
    boolean ourTurn = n.actor == target;
    Node child = n.children[a];
    for (int i = 0; i < count; i++) child.reach[i] = (ourTurn ? own[i] : opp[i]) * n.policy[a][i];
    if (ourTurn) traverse(child, target, child.reach, opp, pass, buffer);
    else traverse(child, target, own, child.reach, pass, buffer);
  }

  private void traverse(Node n, int target, double[] own, double[] opp, Pass pass, Scratch buffer) {
    if (n.actor == -1) {
      if (target == 0) sweep(opp, n.value, n.win, n.loss, buffer);
      else sweep(opp, n.value, -n.loss, -n.win, buffer);
      return;
    }
    boolean ourTurn = n.actor == target;
    boolean br = ourTurn && pass == Pass.BEST_RESPONSE;
    Arrays.fill(n.value, br ? Double.NEGATIVE_INFINITY : 0);
    // Subtrees are disjoint. Finish every child before updating the parent or alternating players.
    if (n == root)
      SolverPool.each(n.actions.length, a -> descend(n, a, target, own, opp, pass, workers[a]));
    for (int a = 0; a < n.actions.length; a++) {
      var child = n.children[a];
      double[] distribution = n.policy[a];
      if (n != root) descend(n, a, target, own, opp, pass, buffer);
      for (int i = 0; i < count; i++) {
        if (br) n.value[i] = max(n.value[i], child.value[i]);
        else n.value[i] += ourTurn ? distribution[i] * child.value[i] : child.value[i];
      }
    }
    if (!ourTurn || pass != Pass.TRAIN) return;
    int size = n.actions.length;
    for (int i = 0; i < count; i++) {
      double norm = 0;
      for (int a = 0; a < size; a++) {
        n.sum[a][i] += averageWeight * own[i] * n.policy[a][i];
        norm +=
            (n.regret[a][i] =
                max(0, discount * n.regret[a][i] + n.children[a].value[i] - n.value[i]));
      }
      for (int a = 0; a < size; a++)
        n.policy[a][i] = norm > 1e-13 ? n.regret[a][i] / norm : 1. / size;
    }
  }

  Result solve(int[] hole, int iterations) {
    int id = Ranges.pair(hole[0], hole[1]), index = -1;
    for (int i = 0; i < count; i++) if (pairs[i] == id) index = i;
    if (index < 0) throw new IllegalArgumentException("Cards overlap the board.");
    double bestGap = Double.POSITIVE_INFINITY;
    for (int t = 1; t <= iterations; t++) {
      averageWeight = pow(t, schedule.power);
      discount = schedule.discount(t);
      traverse(root, 0, priors[0], priors[1], Pass.TRAIN);
      traverse(root, 1, priors[1], priors[0], Pass.TRAIN);
      if (t != iterations && !(t <= 192 && t % 48 == 0) && t % 192 != 0) continue;
      root.freeze();
      traverse(root, 0, priors[0], priors[1], Pass.BEST_RESPONSE);
      double br0 = dot(priors[0], root.value) / normalizer;
      traverse(root, 1, priors[1], priors[0], Pass.BEST_RESPONSE);
      double gap = max(0, br0 + dot(priors[1], root.value) / normalizer);
      double[] mix = new double[root.actions.length];
      for (int a = 0; a < mix.length; a++) mix[a] = root.policy[a][index];
      trace.add(GameSearch.mix(t, root.actions, mix, gap));
      root.checkpoint(gap <= bestGap, t == iterations);
      bestGap = min(gap, bestGap);
    }
    traverse(root, 0, priors[0], priors[1], Pass.AVERAGE);
    double value = dot(priors[0], root.value) / normalizer;
    double[] weights = new double[count], shares = new double[count];
    sweep(priors[1], weights, 1, 1);
    sweep(priors[1], shares, 1, 0);
    List<GameSearch.Line> lines = new ArrayList<>();
    for (int a = 0; a < root.actions.length; a++) {
      var child = root.children[a];
      double folds = 0;
      if (child.actor == 1 && child.actions[0] == -1) {
        double[] mass = new double[count];
        sweep(child.children[0].reach, mass, 1, 1);
        folds = mass[index] / weights[index];
      }
      lines.add(
          new GameSearch.Line(
              root.actions[a],
              root.policy[a][index],
              root.children[a].value[index] / weights[index],
              0,
              clamp(folds, 0., 1.)));
    }
    var s = new Hand.Seat();
    s.pos = position;
    s.profile = profile;
    return new Result(
        new GameSearch.Estimate(
            lines,
            clamp(shares[index] / weights[index], 0., 1.),
            990,
            iterations,
            infos,
            8,
            0,
            List.of(distribution.seats[villain].summarize(s, id))),
        bestGap,
        value,
        leaves);
  }
}
