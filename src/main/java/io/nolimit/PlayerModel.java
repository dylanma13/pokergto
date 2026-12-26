package io.nolimit;

import static java.lang.Math.*;

import java.util.Arrays;

/**
 * An online, masked three-class logistic model of a single player. It only sees public table
 * features. Every prediction is scored before the example is used.
 */
public final class PlayerModel {
  static final int D = 16;
  public double[][] weights = new double[3][D];
  public double[][] squares = new double[3][D];
  public long observations, correct;
  public double logLoss, baselineLoss;
  public long[] counts = new long[3];

  static double[] features(Hand h, int seat, int due, int pot) {
    Hand.Seat s = h.seats[seat];
    double fraction = (double) due / max(1, pot + due);
    boolean late = s.pos.equals("BTN") || s.pos.equals("CO");
    int[] board = h.board();
    int suits = 0, ranks = 0;
    for (int card : board) {
      suits |= 1 << (card % 4);
      ranks |= 1 << (card / 4);
    }
    return new double[] {
      1,
      h.round == 0 ? 1 : 0,
      h.round == 1 ? 1 : 0,
      h.round == 2 ? 1 : 0,
      h.round == 3 ? 1 : 0,
      due > 0 ? 1 : 0,
      fraction * 2,
      log1p((double) s.stack / max(1, pot)) / 4,
      late ? 1 : 0,
      h.live() / 9.,
      min(1, h.raises / 3.),
      Integer.bitCount(ranks) < board.length ? 1 : 0,
      board.length >= 3 && Integer.bitCount(suits) <= 2 ? 1 : 0,
      s.pos.equals("BB") ? 1 : 0,
      due >= s.stack ? 1 : 0,
      h.settings.mode().equals("Hand") ? 1 : 0
    };
  }

  // Returns probabilities in fold, passive, aggressive order.
  double[] predict(double[] x, boolean canRaise) {
    double[] p = new double[3];
    for (int c = 0; c < 3; c++) {
      if (c == 0 && x[5] == 0 || c == 2 && !canRaise) continue;
      double z = c == 1 ? .45 : c == 0 ? -.12 : -.45;
      for (int i = 0; i < D; i++) z += x[i] * weights[c][i];
      p[c] = exp(clamp(z, -15., 15.));
    }
    double sum = p[0] + p[1] + p[2];
    for (int c = 0; c < 3; c++) p[c] /= sum;
    return p;
  }

  void observe(Hand hand, String move) {
    var hero = hand.seats[hand.hero];
    double[] x = features(hand, hand.hero, hand.owed(hero), hand.contestable(hero));
    boolean raise = hand.canRaise(hero);
    double[] p = predict(x, raise);
    int actual =
        switch (move) {
          case "Fold" -> 0;
          case "Bet", "Raise" -> 2;
          default -> 1;
        };
    observe(x, actual, p);
  }

  void observe(double[] x, int actual, double[] p) {
    observations++;
    counts[actual]++;
    logLoss -= log(max(1e-12, p[actual]));
    baselineLoss += log(Arrays.stream(p).filter(v -> v > 0).count());
    int choice = p[0] > p[1] ? 0 : 1;
    if (p[2] > p[choice]) choice = 2;
    if (actual == choice) correct++;
    for (int c = 0; c < 3; c++)
      for (int i = 0; i < D; i++) {
        double g = (p[c] - (actual == c ? 1 : 0)) * x[i] + .0015 * weights[c][i];
        squares[c][i] += g * g;
        weights[c][i] -= .12 * g / sqrt(1 + squares[c][i]);
      }
  }

  double confidence() {
    return observations / (observations + 35.0);
  }
}
