package io.nolimit;

import java.util.function.ToDoubleBiFunction;

/** Integrate a closing heads-up call or effective shove against a frozen response. */
record PreflopTerminal(double value, double folds) {
  static PreflopTerminal evaluate(
      TreeState root,
      int action,
      int heroPair,
      Ranges ranges,
      ToDoubleBiFunction<TreeState, Integer> foldGivenHand) {
    if (root.round != 0 || ranges.actors.length != 2 || action < 0) return null;
    int hero = root.turn;
    int other = ranges.actors[0] == hero ? ranges.actors[1] : ranges.actors[0];
    var response = new TreeState(root);
    response.copy(root);
    boolean pending = response.step(action);
    if (action == 0 && pending) return null;
    if (action > 0 && (!pending || response.canRaise() || response.due() == 0)) return null;
    var terminal = new TreeState(root);
    terminal.copy(response);
    if (pending && terminal.step(0)) return null;
    int[] rank = new int[root.n];
    rank[hero] = 1;
    double win = terminal.payoff(hero, rank, root.paid[hero]);
    rank[other] = 2;
    double lose = terminal.payoff(hero, rank, root.paid[hero]);
    double weighted = 0, folds = 0, total = 0;
    var prior = ranges.seats[other];
    long dead = Ranges.bits(heroPair);
    for (int p : prior.legal) {
      if ((Ranges.bits(p) & dead) != 0) continue;
      double w = prior.weights[p];
      double fold = pending ? foldGivenHand.applyAsDouble(response, p) : 0;
      double equity = PreflopEquity.points(heroPair, p) / (2. * PreflopEquity.BOARDS);
      double call = lose + (win - lose) * equity;
      weighted += w * (fold * (root.pot / 10.) + (1 - fold) * call);
      folds += w * fold;
      total += w;
    }
    return new PreflopTerminal(weighted / total, folds / total);
  }
}
