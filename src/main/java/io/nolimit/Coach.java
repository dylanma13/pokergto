package io.nolimit;

import static io.nolimit.Hand.bb;
import static java.lang.Math.*;

import java.util.*;

/** Converts model output to chip-denominated feedback and size-aware grades. */
final class Coach {
  record Option(
      String action,
      int total,
      double frequency,
      double ev,
      double stderr,
      double folds,
      double gapError) {}

  record Analysis(
      String engine,
      int iterations,
      int rollouts,
      int states,
      int streets,
      Double nashConv,
      Double drift,
      double rangeEquity,
      List<Ranges.Summary> ranges,
      double chosenEv,
      double chosenError,
      boolean custom,
      String board,
      String focus,
      boolean uncertain,
      boolean enumerated,
      boolean exactEquity,
      double gapError,
      List<GameSearch.Checkpoint> checkpoints) {}

  record Report(
      double equity,
      int samples,
      double odds,
      List<Option> options,
      Option best,
      boolean accepted,
      double loss,
      String chosen,
      String explanation,
      String sizing,
      Analysis analysis) {}

  static Option option(Hand hand, GameSearch.Line line) {
    String move =
        line.action() < 0
            ? "Fold"
            : line.action() == 0
                ? (hand.owed(hand.seats[hand.turn]) > 0 ? "Call" : "Check")
                : hand.price > 0 ? "Raise" : "Bet";
    return new Option(
        move,
        max(0, line.action()),
        line.frequency(),
        line.ev(),
        line.stderr(),
        line.foldThrough(),
        line.gapError());
  }

  static List<Option> botOptions(Hand hand, Hand.Seat seat) {
    // A smaller calculation keeps automated play responsive. Only this actor's
    // actual holding is fixed, and only during evaluation.
    GameSearch.Estimate result;
    if (AllIn.applies(hand)) result = AllIn.solve(hand).estimate();
    else if (hand.round == 3 && hand.live() == 2)
      result = new RiverCfr(hand).solve(seat.cards, 48).estimate();
    else {
      var search = new GameSearch(hand, 17, false);
      search.train(1536);
      int deals = hand.owed(seat) > 0 && !hand.canRaise(seat) ? 4096 : 512;
      result = search.evaluate(seat.cards, deals, 0);
    }
    return result.lines().stream().map(l -> option(hand, l)).toList();
  }

  // Chips are tenths of a big blind. Allow half a percent of the pot
  // or 0.025 BB, whichever is larger.
  static double indifference(int pot) {
    return max(.025, pot * .0005);
  }

  static Report grade(Hand hand, String action, int total) {
    var hero = hand.seats[hand.hero];
    int call = hand.owed(hero), pot = hand.contestable(hero);
    boolean sized = "Bet".equals(action) || "Raise".equals(action);
    String passive = call == 0 ? "Check" : "Call", aggressive = hand.price == 0 ? "Bet" : "Raise";
    if (hand.settings.pushFold()
        && hand.hero == 0
        && !("Fold".equals(action) || "Raise".equals(action) && total == hero.initial))
      throw new IllegalArgumentException("Choose fold or all-in.");
    if (sized
        ? (!hand.canRaise(hero)
            || !action.equals(aggressive)
            || total < hero.street + hand.minCost(hero)
            || total > hero.stack + hero.street)
        : !(passive.equals(action) || call > 0 && "Fold".equals(action)))
      throw new IllegalArgumentException("Choose a legal action and amount.");
    int capped = sized ? min(total, hero.street + max(hand.minCost(hero), hand.cap(hero))) : 0;
    int[] grid = new TreeState(hand).rootActions();
    int extra =
        sized && !hand.settings.pushFold() && Arrays.binarySearch(grid, capped) < 0 ? capped : 0;
    var solution = StrategyEngine.solve(hand, extra);
    var estimate = solution.estimate();
    boolean enumerated = solution.enumerated();
    boolean closed = AllIn.applies(hand);
    // Compare all sizes, including the submitted amount, inside the same game.
    var options =
        estimate.lines().stream()
            .map(l -> option(hand, l))
            .sorted(Comparator.comparingInt(o -> o.action.equals("Fold") ? -1 : o.total))
            .toList();
    Option played =
        options.stream()
            .filter(o -> o.action.equals(action) && o.total == capped)
            .findFirst()
            .orElseThrow();
    var best = Collections.max(options, Comparator.comparingDouble(Option::ev));
    double tolerance = indifference(pot);
    var valid =
        options.stream()
            .filter(
                o ->
                    o.action.equals(action)
                        && (best.ev - o.ev <= tolerance
                            || o.frequency >= .04
                                && best.ev - o.ev <= max(tolerance * 2, 1.96 * o.gapError)))
            .toList();
    var match =
        valid.stream()
            .filter(
                o -> !sized || abs(o.total - capped) <= o.total * hand.settings.tolerance() / 100.)
            .min(Comparator.comparingInt(o -> abs(o.total - capped)));
    boolean accepted = match.isPresent();
    double loss = max(0, best.ev - played.ev);
    boolean uncertain = !enumerated && loss > 0 && loss <= 1.96 * played.gapError;
    double odds = (double) call / (pot + call);
    String sizing = "";
    if (sized) {
      if (accepted && match.orElseThrow().total != capped)
        sizing =
            "Your size is within "
                + hand.settings.tolerance()
                + "% of "
                + bb(match.get().total)
                + " BB.";
      else if (!accepted && !valid.isEmpty())
        sizing =
            "Your size is outside the "
                + hand.settings.tolerance()
                + "% tolerance for the recommended sizes.";
      if (total != capped) sizing = (sizing + " Only " + bb(capped) + " BB can be matched.").trim();
    }
    String chosen = move(played, total, call);
    String focus =
        accepted
            ? "On strategy"
            : sized && !valid.isEmpty()
                ? "Bet sizing"
                : action.equals("Fold")
                    ? "Folded too soon"
                    : best.action.equals("Fold")
                        ? "Missed fold"
                        : best.total > 0 && !sized
                            ? (best.action.equals("Raise") ? "Missed raise" : "Missed bet")
                            : sized ? "Unnecessary aggression" : "Review this spot";
    var analysis =
        new Analysis(
            solution.engine(),
            estimate.iterations(),
            estimate.samples(),
            estimate.states(),
            estimate.streetMask(),
            solution.gap(),
            closed || solution.gap() != null ? null : estimate.drift(),
            estimate.equity(),
            estimate.ranges(),
            played.ev,
            played.stderr,
            extra > 0,
            Explanation.texture(hand),
            focus,
            uncertain,
            enumerated,
            solution.exactEquity(),
            played.gapError,
            solution.progress());
    return new Report(
        solution.uniform(),
        solution.equitySamples(),
        odds,
        options,
        best,
        accepted,
        loss,
        chosen,
        Explanation.explain(hand, options, played, best, analysis, closed, odds),
        sizing,
        analysis);
  }

  private static String move(Option o, int total, int call) {
    return switch (o.action) {
      case "Call" -> "Call " + bb(call) + " BB";
      case "Raise" -> "Raise to " + bb(total) + " BB";
      case "Bet" -> "Bet " + bb(total) + " BB";
      default -> o.action;
    };
  }
}
