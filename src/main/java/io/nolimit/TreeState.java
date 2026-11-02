package io.nolimit;

import static java.lang.Math.*;

import java.util.*;

/**
 * Reusable public betting state for a single solver branch. No private cards. A negative action
 * folds, zero checks or calls, and a positive action is the player's target street commitment, in
 * tenths of a big blind.
 */
final class TreeState {
  final int n;
  final int[] chips, paid, street, acted;
  int live, ready, pending, price, minRaise, turn, round, pot, aggressions, originRound;
  final int priorRaises;
  double lastRatio;

  TreeState(Hand h) {
    n = h.seats.length;
    chips = new int[n];
    paid = new int[n];
    street = new int[n];
    acted = new int[n];
    for (int i = 0; i < n; i++) {
      var s = h.seats[i];
      paid[i] = s.paid;
      street[i] = s.street;
      acted[i] = s.actedAt;
      chips[i] = s.stack + s.paid;
      if (!s.folded) live |= 1 << i;
      if (s.ready()) {
        ready |= 1 << i;
        if (s.pending) pending |= 1 << i;
      }
    }
    turn = h.turn;
    price = h.price;
    minRaise = h.lastRaise;
    round = originRound = h.round;
    priorRaises = h.raises;
    pot = h.pot();
    pending |= 1 << turn;
    lastRatio = price / (double) max(10, pot - price);
  }

  TreeState(TreeState root) {
    n = root.n;
    chips = root.chips;
    paid = new int[n];
    street = new int[n];
    acted = new int[n];
    originRound = root.originRound;
    priorRaises = root.priorRaises;
  }

  void copy(TreeState s) {
    System.arraycopy(s.paid, 0, paid, 0, n);
    System.arraycopy(s.street, 0, street, 0, n);
    System.arraycopy(s.acted, 0, acted, 0, n);
    live = s.live;
    ready = s.ready;
    pending = s.pending;
    price = s.price;
    minRaise = s.minRaise;
    turn = s.turn;
    round = s.round;
    pot = s.pot;
    aggressions = s.aggressions;
    lastRatio = s.lastRatio;
  }

  int due() {
    return min(price - street[turn], chips[turn] - paid[turn]);
  }

  int maxTotal() {
    int cap = 0;
    for (int k = ready & ~(1 << turn); k != 0; k &= k - 1) {
      int i = Integer.numberOfTrailingZeros(k);
      cap = max(cap, street[i] + chips[i] - paid[i]);
    }
    return min(cap, street[turn] + chips[turn] - paid[turn]);
  }

  int minTotal() {
    return min(price + minRaise, street[turn] + chips[turn] - paid[turn]);
  }

  boolean canRaise() {
    return (acted[turn] < 0 || price - acted[turn] >= minRaise) && maxTotal() > price;
  }

  /** Root action grid. Extra chips above every rival's reach are refunded. */
  int[] rootActions() {
    TreeSet<Integer> all = new TreeSet<>();
    if (due() > 0) all.add(-1);
    all.add(0);
    if (canRaise()) {
      int low = minTotal(), high = max(low, maxTotal());
      if (round == 0 && price == 10) {
        for (int v : new int[] {20, 25, 30, 40}) all.add(clamp(v, low, high));
      } else {
        for (double f : new double[] {.33, .67, 1, 1.5})
          all.add(clamp(price + (int) round((pot + due()) * f), low, high));
      }
      // Include a shove in the trained grid when stacks are relevant to
      // the pot. Deeper off-grid bets are still evaluated separately.
      if (high - price <= 3 * (pot + due()) || round == 0 && high <= 125) all.add(high);
    }
    return all.stream().mapToInt(Integer::intValue).toArray();
  }

  /** One continuation size, one re-raise. Subsequent streets allow a bet and a raise. */
  int continuationTarget() {
    if (aggressions >= 2 || !canRaise()) return 0;
    int target =
        round == 0 && price == 10
            ? 25
            : price + (int) round((pot + due()) * (round == 0 ? .9 : .67));
    return max(minTotal(), min(maxTotal(), target));
  }

  boolean step(int action) {
    int player = turn, bit = 1 << player;
    if (action < 0) {
      ready &= ~bit;
      live &= ~bit;
    } else {
      int amount = action == 0 ? due() : action - street[player];
      if (action > 0) {
        lastRatio = (double) (action - price) / (pot + due());
        minRaise = max(minRaise, action - price);
        price = action;
        aggressions++;
        pending = ready;
      }
      street[player] += amount;
      paid[player] += amount;
      pot += amount;
      acted[player] = price;
      if (paid[player] >= chips[player]) ready &= ~bit;
    }
    pending &= ready & ~bit;
    if (Integer.bitCount(live) <= 1 || ready == 0) return false;
    if (pending == 0) {
      if (round == 3 || Integer.bitCount(ready) < 2) return false;
      round++;
      lastRatio = 0;
      price = 0;
      minRaise = 10;
      aggressions = 0;
      Arrays.fill(street, 0);
      Arrays.fill(acted, -1);
      pending = ready;
      player = 0; // left of button
    }
    int after = pending & (-1 << (player + 1));
    turn = Integer.numberOfTrailingZeros(after == 0 ? pending : after);
    return Integer.bitCount(ready) > 1 || due() > 0;
  }

  /**
   * Award only the layers the target can win, including uncalled chips. Expected splits use
   * fractional chips. The simulator assigns actual odd chips.
   */
  double payoff(int target, int[] scores, int initialPaid) {
    int cost = paid[target] - initialPaid;
    if ((live & (1 << target)) == 0) return -cost / 10.;
    if (Integer.bitCount(live) == 1) return (pot - cost) / 10.;
    int previous = 0;
    double won = 0;
    while (previous < paid[target]) {
      int next = paid[target], eligible = 0, ties = 0;
      boolean beaten = false;
      for (int i = 0; i < n; i++)
        if (paid[i] > previous) {
          next = min(next, paid[i]);
          eligible++;
          if ((live & (1 << i)) != 0) {
            beaten |= scores[i] > scores[target];
            if (scores[i] == scores[target]) ties++;
          }
        }
      if (!beaten) won += (next - previous) * (double) eligible / ties;
      previous = next;
    }
    return (won - cost) / 10.;
  }
}
