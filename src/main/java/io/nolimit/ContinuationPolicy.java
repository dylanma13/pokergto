package io.nolimit;

import static io.nolimit.GameSearch.*;
import static java.lang.Math.*;

/**
 * Prior probabilities for unvisited or sparsely sampled responses. These inputs are exactly the
 * public and private features encoded in the information set.
 */
final class ContinuationPolicy {
  private ContinuationPolicy() {}

  static double[] prior(
      String style,
      int round,
      int bin,
      int k,
      int pressure,
      boolean canRaise,
      boolean last,
      boolean defend,
      int aggressions,
      int leverage) {
    double x = round == 0 ? .29 + (bin + .5) / 26. : (bin + .5) / BINS;
    double priceBin =
        switch (pressure) {
          case 1 -> .13;
          case 2 -> .24;
          case 3 -> .335;
          case 4 -> .435;
          default -> 0;
        };
    double[] prior = policy(style, round, x, k, priceBin, canRaise, last, pressure > 0);
    if (round == 0) {
      // Calling an open and defending the big blind are different spots.
      // Cold action with several players behind needs a stronger prior.

      double need =
          (aggressions >= 3 ? .665 : aggressions == 2 ? .618 : aggressions == 1 ? .551 : .492)
              + min(5, k - 2) * .006
              + Ranges.tight(style)
              - (defend ? (aggressions >= 2 ? .033 : .066) : 0);
      double play = pressure > 0 ? Ranges.sigmoid((x - need) * 40) : 1;
      double bluff =
          switch (style) {
            case "Maniac" -> .26;
            case "LAG" -> .12;
            case "Nit", "Calling station" -> .007;
            default -> .04;
          };
      double attack =
          !canRaise
              ? 0
              : min(
                  .95,
                  bluff
                      + (style.equals("Calling station") ? .18 : .85)
                          * Ranges.sigmoid(
                              (x - (aggressions >= 1 ? .618 : .548) - Ranges.tight(style)) * 44));
      prior = new double[] {1 - play, play * (1 - attack), play * attack};
    }
    if (leverage > 0 && pressure > 0) {
      // Distinguish a short-stack open jam from an extreme deep-stack overbet.
      double target =
          round == 0
              ? switch (leverage) {
                    case 4 -> .685;
                    case 3 -> .627;
                    case 2 -> .555;
                    default -> .537;
                  }
                  + (aggressions >= 2 ? .036 : 0)
                  + min(5, k - 2) * .006
              : leverage == 2 ? .86 : .76;
      double callChance =
          Ranges.sigmoid((x - target - Ranges.tight(style)) * (round == 0 ? 50 : 20));
      double others = prior[PASS] + prior[RAISE];
      prior[FOLD] = 1 - callChance;
      prior[PASS] *= callChance / others;
      prior[RAISE] *= callChance / others;
    }
    return prior;
  }

  private static double[] policy(
      String style,
      int round,
      double eq,
      int k,
      double odds,
      boolean aggressive,
      boolean last,
      boolean facing) {
    double tight = Ranges.tight(style);
    double field = pow(eq, 1 + .63 * (k - 2));
    double need = odds + tight + (last ? 0 : .045) + (facing ? .17 : 0);
    if (round == 0) need = max(need, .415 + tight + .20 * odds - (last ? .08 : 0));
    double cont =
        facing ? Ranges.sigmoid((round == 0 ? 25 : 14) * ((round == 0 ? eq : field) - need)) : 1;
    double bluff =
        switch (style) {
          case "Maniac" -> .36;
          case "LAG" -> .22;
          case "Nit" -> .027;
          case "Calling station" -> .008;
          case "Recreational" -> .16;
          default -> .09;
        };
    double value =
        Ranges.sigmoid(
            (round == 0 ? 31 : 20)
                * (eq - (round == 0 ? .585 : .76) - tight - .25 * odds - .03 * min(k - 2, 4)));
    double bet =
        aggressive ? min(.95, bluff + (style.equals("Calling station") ? .23 : .78) * value) : 0;
    return new double[] {1 - cont, cont * (1 - bet), cont * bet};
  }
}
