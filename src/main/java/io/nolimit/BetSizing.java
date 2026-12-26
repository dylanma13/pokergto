package io.nolimit;

import static java.lang.Math.*;

import java.util.SplittableRandom;

/** Candidate wagers for the live style bots. Grading never uses a private player forecast. */
final class BetSizing {
  record Offer(int total, double folds, double raises) {}

  private BetSizing() {}

  static Offer choose(Hand h, OpponentPolicy.Style style, double equity, SplittableRandom random) {
    var actor = h.seats[h.turn];
    if (!h.canRaise(actor)) return new Offer(0, .30, 0);
    int pot = h.contestable(actor), due = h.owed(actor);
    boolean opening = h.round == 0 && h.raises == 0;
    double factor = style.size() * random.nextDouble(.78, 1.23);
    if (actor.profile.equals("Recreational")) factor = random.nextDouble(.28, 1.15);
    boolean late = actor.pos.equals("BTN") || actor.pos.equals("CO");
    int desired =
        opening
            ? (late ? 23 : 29) + max(0, h.pot() - 15)
            : h.price + (int) round((pot + due) * (h.round == 0 ? .91 : factor));
    Offer initial = forecast(h, desired);
    // Keep the default style while evidence is sparse. A heads-up estimate of fold
    // equity cannot represent callers or side pots in a multiway hand.
    if (h.live() != 2
        || h.round == 0
        || h.model.observations < 12
        || !h.seats[h.hero].ready()
        || actor.profile.equals("Recreational")) return initial;
    Offer best = initial;
    double score = score(h, initial, equity) + .08 * (pot + due);
    for (double size : new double[] {.33, .67, 1.0}) {
      Offer alternative = forecast(h, h.price + (int) round((pot + due) * size));
      if (alternative.total == initial.total) continue;
      double value = score(h, alternative, equity);
      if (value > score) {
        score = value;
        best = alternative;
      }
    }
    return best;
  }

  // Single-response approximation for selecting a size. Discount equity when a
  // tight opponent continues and penalize re-raises against vulnerable hands.
  private static double score(Hand h, Offer offer, double equity) {
    var actor = h.seats[h.turn];
    var user = h.seats[h.hero];
    int pot = h.contestable(actor);
    int risk = offer.total - actor.street;
    int call = min(user.stack, offer.total - user.street);
    double conditional = clamp(equity - .42 * offer.folds * (1 - equity), 0., 1.);
    double called = conditional * (pot + risk + call) - risk;
    return offer.folds * pot + (1 - offer.folds) * called - offer.raises * (1 - equity) * risk;
  }

  static Offer forecast(Hand h, int desired) {
    var actor = h.seats[h.turn];
    var user = h.seats[h.hero];
    int cost = max(h.minCost(actor), min(h.cap(actor), desired - actor.street));
    if (cost > .8 * actor.stack) cost = max(h.minCost(actor), h.cap(actor));
    int target = actor.street + cost;
    if (!user.ready() || target <= user.street) return new Offer(target, .30, 0);
    int due = min(user.stack, target - user.street);
    int pot = h.contestable(user) + min(cost, max(0, user.paid + user.stack - actor.paid));
    double[] features = PlayerModel.features(h, h.hero, due, pot);
    features[10] = min(1, (h.raises + 1) / 3.);
    boolean raiseOpen =
        user.actedAt < 0 || target - user.actedAt >= max(h.lastRaise, target - h.price);
    boolean canRaise = raiseOpen && user.stack > due && (actor.stack > cost || h.live() > 2);
    double[] prediction = h.model.predict(features, canRaise);
    double confidence = h.model.confidence();
    double fold =
        h.reads.forecast(h.round, due, pot, user.stack, h.foldRate, prediction[0], confidence);
    return new Offer(target, fold, min(1 - fold, confidence * prediction[2]));
  }
}
