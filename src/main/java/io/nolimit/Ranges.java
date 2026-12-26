package io.nolimit;

import static java.lang.Math.*;

import java.util.*;
import java.util.function.IntToDoubleFunction;

/**
 * Distributions over legal hole-card combinations. A public board and public betting history are
 * the only hand data accepted by the constructor. The sampler draws different private cards and a
 * fresh runout for each chance traversal.
 */
final class Ranges {
  static final int PAIRS = 52 * 52;

  static int pair(int a, int b) {
    return max(a, b) * 52 + min(a, b);
  }

  static long bits(int pair) {
    return (1L << (pair / 52)) | (1L << (pair % 52));
  }

  static long mask(int[] cards) {
    long used = 0;
    for (int c : cards) used |= 1L << c;
    return used;
  }

  static int[] hole(int p) {
    return new int[] {p / 52, p % 52};
  }

  static LinkedHashMap<String, int[]> representatives() {
    var result = new LinkedHashMap<String, int[]>();
    for (int r = 12; r >= 0; r--)
      for (int c = 12; c >= 0; c--) {
        int[] cards = {4 * r, 4 * c + (r > c ? 0 : 1)};
        result.put(Cards.group(cards), cards);
      }
    return result;
  }

  // Lazily built, suit-isomorphic starting-hand strength table.
  static class Opening {
    static final double[] TABLE = PreflopEquity.random;
  }

  /**
   * A combination-specific distribution on a fixed public board. Rank lookup for future streets is
   * intentionally coarser than this root representation.
   */
  private static final Map<String, double[]> BOARDS = new LinkedHashMap<>(32, .75f, true);

  static double[] strengths(int[] board) {
    if (board.length == 0) return Opening.TABLE;
    String key = Arrays.toString(board);
    synchronized (BOARDS) {
      double[] value = BOARDS.get(key);
      if (value != null) return value;
    }
    double[] computed = BoardEquity.compute(board);
    synchronized (BOARDS) {
      BOARDS.put(key, computed);
      if (BOARDS.size() > 64) BOARDS.remove(BOARDS.keySet().iterator().next());
    }
    return computed;
  }

  record Summary(String pos, String style, double combos, double topDecile) {}

  static final class Distribution {
    final int[] legal;
    final double[] cum;
    final double[] weights = new double[PAIRS];
    final double sum;
    private final double[] containing = new double[52];
    private final int cards;
    private final boolean uniform;

    Distribution(int[] deck, IntToDoubleFunction weight) {
      legal = new int[deck.length * (deck.length - 1) / 2];
      cum = new double[legal.length];
      double total = 0;
      cards = deck.length;
      boolean equal = true;
      int n = 0;
      for (int a : deck)
        for (int b : deck)
          if (a > b) {
            int id = pair(a, b);
            legal[n] = id;
            total += weights[id] = weight.applyAsDouble(id);
            containing[a] += weights[id];
            containing[b] += weights[id];
            if (n > 0 && weights[id] != weights[legal[0]]) equal = false;
            cum[n++] = total;
          }
      sum = total;
      uniform = equal;
    }

    // Previously dealt cards remove entire rows of combinations. A pair
    // containing two blockers was removed twice, so restore it once.
    double remainingRatio(long blockers) {
      if (uniform || blockers == 0) return 1;
      int left = cards - Long.bitCount(blockers);
      double available = sum;
      for (long used = blockers; used != 0; used &= used - 1) {
        int a = Long.numberOfTrailingZeros(used);
        available -= containing[a];
        for (long rest = used & (used - 1); rest != 0; rest &= rest - 1)
          available += weights[pair(a, Long.numberOfTrailingZeros(rest))];
      }
      // Divide by the unblocked fraction under uniform dealing. This is
      // constant over samples and keeps typical regret weights near one.
      return available / sum * (cards * (cards - 1.)) / (left * (left - 1.));
    }

    int draw(SplittableRandom rng, long dead) {
      for (int k = 0; k < 20; k++) {
        int i = Arrays.binarySearch(cum, rng.nextDouble() * sum);
        int p = legal[i < 0 ? -i - 1 : i];
        if ((bits(p) & dead) == 0) return p;
      }
      // Unusually concentrated ranges can collide often. Sampling from the
      // remaining weights is exact conditional on the cards already dealt.
      double total = 0;
      for (int p : legal) if ((bits(p) & dead) == 0) total += weights[p];
      double at = rng.nextDouble() * total;
      for (int p : legal) if ((bits(p) & dead) == 0 && (at -= weights[p]) <= 0) return p;
      throw new IllegalStateException("No available combinations");
    }

    Summary summarize(Hand.Seat s, int blocked) {
      double total = 0, squares = 0, premium = 0;
      for (int p : legal)
        if ((bits(p) & bits(blocked)) == 0) {
          double w = weights[p];
          total += w;
          squares += w * w;
          if (Opening.TABLE[p] >= .62) premium += w;
        }
      return new Summary(s.pos, s.profile, total * total / squares, premium / total);
    }
  }

  final Distribution[] seats;
  final double[] strength;
  final int[] board;
  final long dead;
  final int[] actors;
  final int focus;
  private final int[] order;

  // The distribution tables are immutable after construction. Sampling order is worker-local.
  Ranges(Ranges base) {
    focus = base.focus;
    board = base.board;
    strength = base.strength;
    dead = base.dead;
    seats = base.seats;
    actors = base.actors;
    order = actors.clone();
  }

  Ranges(Hand h, int focus, boolean exploit) {
    this(h, focus, exploit, false);
  }

  static Ranges forOpponent(Hand h) {
    return new Ranges(h, h.turn, true, true);
  }

  private Ranges(Hand h, int focus, boolean exploit, boolean adapt) {
    this.focus = focus;
    board = h.board();
    dead = mask(board);
    var byStreet = new double[4][];
    byStreet[h.round] = strength = strengths(board);
    int[] deck = Cards.remaining(board);
    seats = new Distribution[h.seats.length];
    actors = new int[h.live()];
    int n = 0;
    for (int i = 0; i < h.seats.length; i++) {
      final int pos = i;
      if (h.seats[i].folded) continue;
      actors[n++] = i;
      var events = h.actions.stream().filter(e -> e.seat() == pos).toList();
      for (var e : events)
        if (byStreet[e.round()] == null)
          byStreet[e.round()] = strengths(Arrays.copyOf(board, e.round() == 0 ? 0 : e.round() + 2));
      String style = exploit && i != focus ? h.seats[i].profile : "GTO";
      // Widen the range behind a frequent aggressor's bet. The population
      // model always retains some weight, even after a long session.
      seats[i] =
          new Distribution(
              deck,
              id -> {
                double w = 1;
                for (var e : events) {
                  double x = byStreet[e.round()][id];
                  double action = likelihood(e, x, h.seats[pos].pos, style);
                  if (adapt
                      && pos == h.hero
                      && (e.move().equals("Bet") || e.move().equals("Raise"))) {
                    double amount =
                        h.model.confidence()
                            * clamp(
                                (h.reads.aggression(e.round(), h.aggression) - .30) * 1.2, 0., .72);
                    if (e.amount() - e.price() > e.pot() + e.price())
                      amount = clamp(amount + h.reads.overbetAdjustment(e.round()), 0., .8);
                    action = action * (1 - amount) + .28 * amount;
                  }
                  w *= action;
                }
                // In constructed postflop spots, surviving a prior round adds a
                // weak preflop selection prior; it never disallows a legal holding.
                if (h.round > 0 && !h.fromHand && h.settings.mode().equals("Drill")) {
                  double k = style.equals("Nit") ? 13 : style.equals("Calling station") ? 4 : 7;
                  w *= .25 + .75 * sigmoid(k * (Opening.TABLE[id] - .48));
                }
                return max(1e-7, w);
              });
    }
    order = actors.clone();
  }

  static double sigmoid(double x) {
    return 1 / (1 + exp(-x));
  }

  static double tight(String style) {
    return switch (style) {
      case "Nit" -> .09;
      case "TAG" -> .035;
      case "LAG" -> -.05;
      case "Maniac" -> -.12;
      case "Calling station" -> -.08;
      case "Recreational" -> -.02;
      default -> 0;
    };
  }

  static double likelihood(Hand.Event e, double x, String pos, String style) {
    double price = (double) e.price() / max(1, e.pot() + e.price());
    double size = (double) e.amount() / max(1, e.pot());
    double threshold = (e.round() == 0 ? .53 : .61) + tight(style);
    if (e.round() == 0) {
      if (pos.startsWith("UTG")) threshold += .045;
      if (pos.equals("BTN") || pos.equals("CO")) threshold -= .035;
    }
    double bluff =
        switch (style) {
          case "Maniac" -> .25;
          case "LAG" -> .16;
          case "Nit", "Calling station" -> .02;
          default -> .075;
        };
    // A 100 BB open jam carries different information than a regular raise.
    // Scale the premium threshold and the bluff tail separately, keeping every pair possible.
    if (e.round() == 0
        && (e.move().equals("Raise") || e.move().equals("Call"))
        && (size > 2 || e.amount() >= 150 && price > .28)) {
      double stress = clamp(log(e.amount() / 80.) / log(10), 0., 1.);
      if (e.price() >= 30) stress = max(stress, .42);
      if (e.move().equals("Call")) stress = max(stress, .55);
      double premium = .513 + .183 * stress + tight(style) * .56;
      double tail = bluff * (.18 - .15 * stress);
      return tail + (.98 - tail) * sigmoid((x - premium) * (33 + 20 * stress));
    }
    if (e.round() > 0 && size > 1.5 && (e.move().equals("Raise") || e.move().equals("Bet"))) {
      double leverage = clamp(log(size / 1.5) / log(8), 0., 1.);
      double premium = .72 + .17 * leverage + .45 * tight(style);
      return .003
          + bluff * (1 - x) * (.75 - .42 * leverage)
          + .84 * sigmoid((x - premium) * (14 + 6 * leverage));
    }
    double value = sigmoid((e.round() == 0 ? 26 : 11) * (x - threshold - .045 * min(2, size)));
    double pressure =
        clamp(bluff * (1 - x) + value * (style.equals("Calling station") ? .42 : .85), .015, .96);
    return switch (e.move()) {
      case "Bet", "Raise" -> pressure;
      case "Check" -> 1 - pressure;
      case "Call" -> (1 - pressure) * (.04 + .96 * sigmoid(12 * (x - max(price, threshold - .15))));
      default -> 1;
    };
  }

  void resetOrder() {
    System.arraycopy(actors, 0, order, 0, actors.length);
  }

  double deal(SplittableRandom rng, int fixed, int[] holes, int[] runout) {
    long used = dead;
    double weight = 1;
    if (fixed >= 0) {
      used |= bits(fixed);
      holes[focus] = fixed;
    }
    if (actors.length == 2 && fixed < 0) {
      // Draw the joint product conditioned on both hands being disjoint.
      // Sequential conditional draws alone would overweight blocked pairs.
      int left = actors[0], right = actors[1];
      do {
        holes[left] = seats[left].draw(rng, dead);
        holes[right] = seats[right].draw(rng, dead);
      } while ((bits(holes[left]) & bits(holes[right])) != 0);
      used |= bits(holes[left]) | bits(holes[right]);
    } else {
      // With many players, rejection of whole deals can be expensive.
      // Sample sequentially and return the product of conditional normalizers.
      // This corrects the extra mass assigned to hands blocking later ranges.
      for (int i = 0; i < order.length; i++) {
        int r = rng.nextInt(i, order.length);
        int s = order[r];
        order[r] = order[i];
        order[i] = s;
        if (s == focus && fixed >= 0) continue;
        if (actors.length > 2) weight *= seats[s].remainingRatio(used & ~dead);
        int p = seats[s].draw(rng, used);
        holes[s] = p;
        used |= bits(p);
      }
    }
    System.arraycopy(board, 0, runout, 0, board.length);
    for (int k = board.length; k < 5; k++) {
      int c;
      do {
        c = rng.nextInt(52);
      } while ((used & (1L << c)) != 0);
      used |= 1L << c;
      runout[k] = c;
    }
    return weight;
  }
}
