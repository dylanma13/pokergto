package io.nolimit;

import java.util.*;

/**
 * Prequential fold prediction on synthetic players. Each model predicts before the action is
 * generated. The fixed prices have different fold frequencies, and the "switch" player reverses
 * their size preference halfway through.
 */
public final class AdaptationAudit {
  private enum Behavior {
    FLAT,
    SIZE_SENSITIVE,
    SWITCH,
    STREET_SENSITIVE;

    double probability(int decision, int price, int street) {
      double p =
          switch (price) {
            case 0 -> .15;
            case 1 -> .35;
            case 2 -> .65;
            default -> .80;
          };
      return switch (this) {
        case FLAT -> .40;
        case SIZE_SENSITIVE -> p;
        case SWITCH -> decision < 128 ? p : 1 - p;
        case STREET_SENSITIVE -> street == 1 ? p : street == 2 ? .4 : 1 - p;
      };
    }
  }

  private static class Scores {
    int n;
    double baseline, model, adjusted;

    void add(double global, double prior, double prediction, int label) {
      n++;
      baseline += (global - label) * (global - label);
      model += (prior - label) * (prior - label);
      adjusted += (prediction - label) * (prediction - label);
    }

    void print(Behavior behavior, int window) {
      System.out.printf(
          Locale.ROOT,
          "%s,%d,%d,%.8f,%.8f,%.8f%n",
          behavior,
          window * 64 + 1,
          n,
          baseline / n,
          model / n,
          adjusted / n);
    }
  }

  public static void main(String[] args) {
    int sessions = Integer.parseInt(args[0]);
    long seed = Long.parseLong(args[1]);
    System.out.println(
        "synthetic_player,first_move,observations,global_brier,base_brier,adjusted_brier");
    for (var behavior : Behavior.values()) {
      var rng = new SplittableRandom(seed);
      var scores = new Scores[] {new Scores(), new Scores(), new Scores(), new Scores()};
      for (int session = 0; session < sessions; session++) {
        var model = new PlayerModel();
        var reads = new TableReads();
        for (int t = 0; t < 256; t++) {
          int price = rng.nextInt(4);
          int street = behavior == Behavior.STREET_SENSITIVE ? rng.nextInt(1, 4) : 1;
          double global = (model.counts[0] + 3.) / (10 + model.observations);
          var config =
              new Settings(
                  "Drill",
                  2,
                  "BB",
                  100,
                  100,
                  "TAG",
                  Settings.STREETS[street],
                  "Unopened",
                  "",
                  "",
                  10);
          var h = new Hand(config, rng.nextLong(), .3, global, model, -1, reads);
          // Build an unopened BB decision, then have the bot lead into the player on the button.
          h.hero = 0;
          h.seats[0].profile = "You";
          h.seats[1].profile = "TAG";
          int size =
              switch (price) {
                case 0 -> h.pot() / 4;
                case 1 -> h.pot() / 2;
                case 2 -> h.pot();
                default -> h.seats[1].stack;
              };
          var forecast = BetSizing.forecast(h, size);
          h.act("Bet", forecast.total());
          h.advance(false);
          var user = h.seats[h.hero];
          int due = h.owed(user), pot = h.contestable(user);
          var x = PlayerModel.features(h, h.hero, due, pot);
          var p = model.predict(x, h.canRaise(user));
          double prior = (1 - model.confidence()) * global + model.confidence() * p[0];
          if (Math.abs(
                  forecast.folds()
                      - reads.forecast(
                          h.round, due, pot, user.stack, global, p[0], model.confidence()))
              > 1e-10) throw new AssertionError("Forecast does not match real bet");
          boolean fold = rng.nextDouble() < behavior.probability(t, price, street);
          scores[t / 64].add(global, prior, forecast.folds(), fold ? 1 : 0);
          boolean raise = rng.nextDouble() < .2 && h.canRaise(user);
          String action = fold ? "Fold" : raise ? "Raise" : "Call";
          reads.observe(h, action, action.equals("Raise") ? user.street + h.minCost(user) : 0);
          model.observe(h, action);
        }
      }
      for (int i = 0; i < scores.length; i++) scores[i].print(behavior, i);
    }
  }
}
