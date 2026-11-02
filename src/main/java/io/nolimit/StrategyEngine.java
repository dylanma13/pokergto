package io.nolimit;

import java.util.ArrayList;
import java.util.List;

/** Select a solver for a public decision. Keep equity precision separate from betting precision. */
final class StrategyEngine {
  private StrategyEngine() {}

  record Solution(
      String engine,
      GameSearch.Estimate estimate,
      double uniform,
      int equitySamples,
      boolean exactEquity,
      boolean enumerated,
      Double gap,
      List<GameSearch.Checkpoint> progress) {}

  static Solution solve(Hand hand, int extra) {
    int[] hole = hand.seats[hand.hero].cards;
    boolean deep = hand.settings.deep(), headsUp = hand.live() == 2;
    if (hand.settings.pushFold()) return PushFold.at(hand.settings.depth()).solve(hand);
    if (AllIn.applies(hand)) {
      var result = AllIn.solve(hand);
      return new Solution(
          "All-in enumeration",
          result.estimate(),
          result.uniform(),
          result.estimate().samples(),
          true,
          true,
          null,
          List.of());
    }
    boolean threeWay = hand.live() == 3 && hand.round > 0;
    boolean exact = headsUp || threeWay;
    int samples = deep ? 24000 : 8000;
    double uniform =
        threeWay
            ? 0
            : headsUp
                ? Ranges.strengths(hand.board())[Ranges.pair(hole[0], hole[1])]
                : Cards.equity(hole, hand.board(), hand.live() - 1, samples);
    if (headsUp && hand.round == 3 && !hand.settings.exploit()) {
      var solver = new RiverCfr(hand, extra);
      var river = solver.solve(hole, deep ? 768 : 192);
      return new Solution(
          "River CFR+",
          river.estimate(),
          uniform,
          river.estimate().samples(),
          true,
          true,
          river.nashConv(),
          solver.trace);
    }
    var lanes = GameSearch.parallel(hand, extra, deep ? 96000 : 24000);
    var game = lanes[0];
    GameSearch.Estimate estimate;
    boolean enumerate = headsUp && (hand.round >= 2 || hand.round == 1 && deep);
    if (enumerate) {
      estimate = hand.round == 1 ? GameSearch.enumerateFlop(lanes, hole) : game.enumerateLate(hole);
      samples = estimate.samples();
    } else {
      estimate = game.evaluate(hole, deep ? 16000 : 4096, 0);
      if (threeWay) {
        var share = ThreeWay.count(hole, game.ranges).equity();
        samples = share.count();
        uniform = share.uniform();
        estimate = estimate.withEquity(share.weighted());
      } else if (headsUp) {
        var ranges = game.ranges;
        int rival = ranges.actors[0] == hand.hero ? ranges.actors[1] : ranges.actors[0];
        var share = AllIn.measure(hole, hand.board(), ranges.seats[rival]);
        samples = share.count();
        estimate = estimate.withEquity(share.weighted());
      }
    }
    String engine = hand.settings.exploit() ? "Profile response" : "Multi-street MCCFR+";
    // Last point displays the policy after the hand-specific resolve. Keep
    // the training trace immutable for concurrent reads and chart requests.
    var progress = new ArrayList<>(game.trace);
    if (!progress.isEmpty() && progress.getLast().iterations() == estimate.iterations())
      progress.removeLast();
    var lines = estimate.lines();
    progress.add(
        GameSearch.mix(
            estimate.iterations(),
            lines.stream().mapToInt(GameSearch.Line::action).toArray(),
            lines.stream().mapToDouble(GameSearch.Line::frequency).toArray(),
            null));
    return new Solution(
        engine, estimate, uniform, samples, exact, enumerate, null, List.copyOf(progress));
  }
}
