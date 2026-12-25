package io.riverlab;

import static io.riverlab.Hand.bb;
import static java.lang.Math.*;

import java.util.*;

/** Converts real stack sizes to the solver grid, then grades the submitted action. */
final class Coach {
  record Option(String action, int total, double frequency, double ev) {}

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
      String sizing) {}

  static List<Option> options(Hand hand, Hand.Seat seat, double equity, int iterations) {
    int call = hand.owed(seat), pot = hand.contestable(seat), cap = hand.cap(seat);
    var sizes = new TreeSet<Integer>();
    if (hand.canRaise(seat)) {
      int min = hand.minCost(seat);
      for (double f : new double[] {.33, .67, 1, 1.5}) {
        int cost = call + (int) round(f * (pot + call));
        sizes.add(max(min, min(cap, cost)));
      }
      if (hand.round == 0 && hand.price == 10) sizes.add(max(min, min(cap, 25 - seat.street)));
      sizes.add(max(min, cap));
    }
    // A smaller opponent cannot pay more than their stack. Any excess is returned.
    double[] wagers = sizes.stream().mapToDouble(x -> min(cap, x) / 10.0).toArray();
    var strategy =
        new StreetSolver(
                pot / 10.0,
                call / 10.0,
                hand.canRaise(seat) ? cap / 10.0 : 0,
                wagers,
                hand.live() - 1)
            .solve(equity, iterations);
    var options = new ArrayList<Option>();
    int i = 0;
    if (call > 0) options.add(new Option("Fold", 0, strategy.frequency()[i], strategy.ev()[i++]));
    options.add(
        new Option(call == 0 ? "Check" : "Call", 0, strategy.frequency()[i], strategy.ev()[i++]));
    for (int cost : sizes)
      options.add(
          new Option(
              hand.price == 0 ? "Bet" : "Raise",
              seat.street + cost,
              strategy.frequency()[i],
              strategy.ev()[i++]));
    return options;
  }

  static Report grade(Hand hand, String action, int total) {
    var hero = hand.seats[hand.hero];
    int call = hand.owed(hero), pot = hand.contestable(hero), villains = hand.live() - 1;
    double equity = Cards.equity(hero.cards, hand.board(), villains, 8000);
    double odds = (double) call / (pot + call);
    var options = options(hand, hero, equity, 360);
    var best = Collections.max(options, Comparator.comparingDouble(Option::ev));
    double eps = max(.025, pot / 10.0 * .005);
    boolean sized = action.equals("Raise") || action.equals("Bet");
    int capped = sized ? min(total, hero.street + hand.cap(hero)) : 0;
    var matching = options.stream().filter(o -> o.action.equals(action)).toList();
    if (matching.isEmpty()) throw new IllegalArgumentException("This action is unavailable.");
    Option nearest = Collections.min(matching, Comparator.comparingInt(o -> abs(o.total - capped)));
    var preferred =
        matching.stream().filter(o -> o.frequency >= .04 || best.ev - o.ev <= eps).toList();
    var inBand =
        preferred.stream()
            .filter(
                o -> !sized || abs(o.total - capped) <= o.total * hand.settings.tolerance() / 100.0)
            .min(Comparator.comparingInt(o -> abs(o.total - capped)));
    Option proxy = inBand.orElse(nearest);
    boolean accepted = inBand.isPresent();
    double loss = max(0, best.ev - proxy.ev);
    String sizing =
        sized
            ? (accepted
                    ? "Within ±" + hand.settings.tolerance() + "% of a supported size."
                    : preferred.isEmpty()
                        ? "No aggressive size met the strategy threshold."
                        : "Outside ±" + hand.settings.tolerance() + "% of the supported sizes.")
                + " EV uses the "
                + bb(proxy.total)
                + " BB model size."
            : "";
    String reason =
        call == 0
            ? "Checking keeps the pot small and gives the field a chance to bet."
            : String.format(
                Locale.ROOT,
                "Calling costs %s BB to contest %s BB. That needs %.1f%% equity at showdown.",
                bb(call),
                bb(pot + call),
                100 * odds);
    String advice =
        switch (best.action) {
          case "Fold" ->
              "The model favors folding because continuing returns less than the chips it risks.";
          case "Call" -> "Calling keeps weaker hands in without reopening the betting yourself.";
          case "Check" ->
              "The model values a free showdown or a chance to catch a bluff more than betting"
                  + " now.";
          default ->
              equity > 1.0 / hand.live()
                  ? "The model favors pressure for value. Stronger sizing can earn more from calls."
                  : "Fold equity makes an aggressive line attractive even with a below-average"
                        + " share of the pot.";
        };
    String chosen =
        action
            + (sized
                ? " " + bb(total) + " BB"
                : call > 0 && action.equals("Call") ? " " + bb(call) + " BB" : "");
    return new Report(
        equity,
        hand.round == 3 && villains == 1 ? 990 : 8000,
        odds,
        options,
        best,
        accepted,
        loss,
        chosen,
        reason + " " + advice,
        sizing);
  }
}
