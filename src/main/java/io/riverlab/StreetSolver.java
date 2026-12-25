package io.riverlab;

import static java.lang.Math.*;

import java.util.*;

/**
 * Full traversal CFR+ for a finite one-street game. One root player, one field player. At each
 * information set the acting player observes only their own private bucket. Utilities are net chips
 * from this decision. The field minimizes the root payoff.
 */
final class StreetSolver {
  static final int TYPES = 16;

  record Result(double[] frequency, double[] ev, double gap) {}

  static final class Node {
    final double[] regret, policy, delta, sum;

    Node(int size) {
      regret = new double[size];
      policy = new double[size];
      sum = new double[size];
      delta = new double[size];
      Arrays.fill(policy, 1.0 / size);
    }

    double value(double[] actions) {
      double v = 0;
      for (int a = 0; a < policy.length; a++) v += policy[a] * actions[a];
      return v;
    }

    void regret(double[] actions, double value, double reach) {
      for (int a = 0; a < policy.length; a++) delta[a] += reach * (actions[a] - value);
    }

    void update(double weight, double ownReach) {
      double total = 0;
      for (int i = 0; i < policy.length; i++) {
        sum[i] += weight * ownReach * policy[i];
        total += regret[i] = max(0, regret[i] + delta[i]);
        delta[i] = 0;
      }
      normalize(regret, total);
    }

    void average() {
      normalize(sum, Arrays.stream(sum).sum());
    }

    void normalize(double[] weights, double total) {
      for (int i = 0; i < policy.length; i++)
        policy[i] = total > 0 ? weights[i] / total : 1.0 / policy.length;
    }
  }

  private final double pot, call, stab;
  private int bucket;
  private double withinBucket;
  private final double[] bets, mass = new double[TYPES];
  private final Node[] root = new Node[TYPES], afterCheck = new Node[TYPES];
  private final Node[][] reply = new Node[TYPES][];
  private final int passive, firstRaise, count;
  private final double[] actions, response = new double[2], facing = new double[2];

  StreetSolver(double pot, double call, double cap, double[] bets, int opponents) {
    this.pot = pot;
    this.call = call;
    this.bets = bets;
    stab = min(cap, max(1, round(pot * .65 * 10) / 10.0));
    passive = call > 0 ? 1 : 0;
    firstRaise = passive + 1;
    count = firstRaise + bets.length;
    actions = new double[count];
    for (int i = 0; i < TYPES; i++) {
      // CDF of the maximum of independent uniform strengths.
      mass[i] = pow((i + 1.0) / TYPES, opponents) - pow((double) i / TYPES, opponents);
      root[i] = new Node(count);
      afterCheck[i] = new Node(2);
      reply[i] = new Node[count];
      for (int j = 0; j < count; j++) reply[i][j] = new Node(2);
    }
  }

  private void traverse(int h, int v, boolean train) {
    // Other buckets use their midpoint. Put the observed type at its
    // measured percentile inside its interval, preserving call equity.
    double win = h == v ? (h == bucket ? withinBucket : .5) : h > v ? 1 : 0;
    Node hero = root[h];
    if (call > 0) {
      actions[0] = 0;
      actions[1] = win * (pot + call) - call;
    } else {
      // Check-check or check -> 65% stab -> fold/call.
      Node field = reply[v][0], last = afterCheck[h];
      facing[0] = 0;
      facing[1] = win * (pot + 2 * stab) - stab;
      response[0] = win * pot;
      response[1] = last.value(facing);
      actions[0] = field.value(response);
      if (train) {
        last.regret(facing, response[1], mass[v] * field.policy[1]);
        field.regret(response, actions[0], -hero.policy[0] / TYPES);
      }
    }
    for (int a = firstRaise; a < count; a++) {
      Node field = reply[v][a];
      double cost = bets[a - firstRaise];
      response[0] = pot;
      response[1] = win * (pot + 2 * cost - call) - cost;
      actions[a] = field.value(response);
      if (train) field.regret(response, actions[a], -hero.policy[a] / TYPES);
    }
    if (train) hero.regret(actions, hero.value(actions), mass[v]);
  }

  Result solve(double equity, int iterations) {
    double below = 0;
    bucket = 0;
    while (bucket < TYPES - 1 && below + mass[bucket] < equity) below += mass[bucket++];
    withinBucket = clamp((equity - below) / mass[bucket], 0.0, 1.0);
    for (int t = 1; t <= iterations; t++) {
      for (int h = 0; h < TYPES; h++) for (int v = 0; v < TYPES; v++) traverse(h, v, true);
      for (int i = 0; i < TYPES; i++) {
        double weight = max(0, t - iterations / 4);
        afterCheck[i].update(weight, root[i].policy[0]);
        root[i].update(weight, 1);
        for (Node n : reply[i]) n.update(weight, 1);
      }
    }
    for (int i = 0; i < TYPES; i++) {
      root[i].average();
      afterCheck[i].average();
      for (Node n : reply[i]) n.average();
    }
    double[] ev = new double[count];
    for (int v = 0; v < TYPES; v++) {
      traverse(bucket, v, false);
      for (int a = 0; a < count; a++) ev[a] += mass[v] * actions[a];
    }
    double best = Arrays.stream(ev).max().orElseThrow();
    return new Result(root[bucket].policy.clone(), ev, max(0, best - root[bucket].value(ev)));
  }
}
