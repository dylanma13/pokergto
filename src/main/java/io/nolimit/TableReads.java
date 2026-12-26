package io.nolimit;

import static java.lang.Math.*;

import java.util.*;

/**
 * Public, price-specific evidence that complements PlayerModel. A repeated pattern on one street
 * fades as the player changes their response to comparable opportunities. Only the browser's sealed
 * progress carries these counters between hands.
 */
public final class TableReads {
  private static final double KEEP = .94;
  private static final int PRICES = 4;
  private static final String[] LABELS = {"Under 20%", "20–30%", "Over 30%", "All-in call"};

  public static final class Observations {
    public long total, positive;
    public double recent, hits, shortCount, shortHits;

    void add(boolean hit) {
      total++;
      if (hit) positive++;
      recent = KEEP * recent + 1;
      hits = KEEP * hits + (hit ? 1 : 0);
      shortCount = .74 * shortCount + 1;
      shortHits = .74 * shortHits + (hit ? 1 : 0);
    }

    double blend(double prior, double priorWeight) {
      return (hits + priorWeight * prior) / (recent + priorWeight);
    }
  }

  public Observations[] folds = empty(4 * PRICES);
  public long forecasts;
  public double[] forecastLoss = new double[4];
  public Observations[] attacks = empty(4);
  public Observations[] bigBets = empty(4);

  private static Observations[] empty(int n) {
    Observations[] entries = new Observations[n];
    Arrays.setAll(entries, i -> new Observations());
    return entries;
  }

  private static int bucket(int street, int cost, int pot, int stack) {
    double required = cost / (double) max(1, pot + cost);
    return street * PRICES + (cost >= stack ? 3 : required < .20 ? 0 : required <= .30 ? 1 : 2);
  }

  void observe(Hand h, String action, int total) {
    var user = h.seats[h.hero];
    int due = h.owed(user), pot = h.contestable(user);
    if (due > 0) {
      var x = PlayerModel.features(h, h.hero, due, pot);
      var base = h.model.predict(x, h.canRaise(user));
      double[] predictions =
          estimates(h.round, due, pot, user.stack, h.foldRate, base[0], h.model.confidence());
      int label = action.equals("Fold") ? 1 : 0;
      for (int i = 0; i < forecastLoss.length; i++) {
        double error = predictions[i] - label;
        forecastLoss[i] = .975 * forecastLoss[i] + error * error;
      }
      forecasts++;
      folds[bucket(h.round, due, pot, user.stack)].add(label == 1);
    }
    if (!h.canRaise(user)) return;
    boolean aggressive = action.equals("Raise") || action.equals("Bet");
    attacks[h.round].add(aggressive);
    // Compare only spots with room for an overbet or a meaningful all-in.
    if (user.stack - due >= .75 * (pot + due)) {
      int extra = min(total - user.street, h.cap(user)) - due;
      bigBets[h.round].add(aggressive && (extra > pot + due || total == user.street + user.stack));
    }
  }

  // Discount past Brier losses so that a change in behavior can displace
  // the old winner. Every prediction above is scored before training.
  double forecast(
      int street, int price, int pot, int stack, double global, double model, double confidence) {
    double[] p = estimates(street, price, pot, stack, global, model, confidence);
    double mass = 0, sum = 0;
    for (int i = 0; i < p.length; i++) {
      double w = exp(-3.5 * forecastLoss[i]) * (i == 0 ? 2. : 1.);
      mass += w;
      sum += p[i] * w;
    }
    // Older browser histories have a trained PlayerModel but no calibration
    // samples. Preserve that forecast while collecting the first few labels.
    double learned = min(1., forecasts / 8.);
    return (1 - learned) * p[1] + learned * (sum / mass);
  }

  private double[] estimates(
      int street, int price, int pot, int stack, double global, double model, double confidence) {
    double prior = (1 - confidence) * global + confidence * model;
    var o = folds[bucket(street, price, pot, stack)];
    double immediate = (o.shortHits + 3 * global) / (o.shortCount + 3);
    return new double[] {global, prior, foldsAt(street, price, pot, stack, prior), immediate};
  }

  double foldsAt(int street, int price, int pot, int stack, double prior) {
    return folds[bucket(street, price, pot, stack)].blend(prior, 9.);
  }

  double aggression(int street, double prior) {
    return attacks[street].blend(prior, 12.);
  }

  // A price-specific adjustment only when the player has faced real opportunities
  // to bet big. The default contributes no evidence.
  double overbetAdjustment(int street) {
    return clamp(bigBets[street].blend(.10, 14.) - .10, -.06, .30);
  }

  record Read(String street, String price, long faced, long folded, double recentFold) {}

  List<Read> summary() {
    List<Read> rows = new ArrayList<>();
    for (int i = 0; i < folds.length; i++) {
      var o = folds[i];
      if (o.total >= 5)
        rows.add(
            new Read(
                Settings.STREETS[i / PRICES],
                LABELS[i % PRICES],
                o.total,
                o.positive,
                o.hits / o.recent));
    }
    rows.sort(Comparator.comparingLong(Read::faced).reversed());
    return rows.stream().limit(4).toList();
  }
}
