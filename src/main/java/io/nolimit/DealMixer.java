package io.nolimit;

import static java.lang.Math.*;

import java.util.*;

/**
 * A shuffled cycle for positions and separate decks of training targets. Only the hero's cards and
 * the board visible at the decision take part in selection. Hand deals all other cards from a fresh
 * remaining deck after a candidate has been accepted.
 */
final class DealMixer {
  enum Type {
    MISS,
    DRAW,
    PAIR,
    VALUE
  }

  static final class Rotation {
    public Map<Integer, List<Integer>> seats = new HashMap<>();
    public Map<Integer, Integer> last = new HashMap<>();
    public List<Integer> streets = new ArrayList<>(), actions = new ArrayList<>();
    public Map<Integer, List<Integer>> targets = new HashMap<>();
    public int lastStreet = -1;
  }

  private final Rotation r;
  private final SplittableRandom rng;

  DealMixer(Rotation r, long seed) {
    this.r = r;
    this.rng = new SplittableRandom(seed);
  }

  private int draw(List<Integer> bag, int avoid, int... choices) {
    if (bag.isEmpty()) for (int c : choices) bag.add(c);
    int i = rng.nextInt(bag.size());
    if (bag.get(i) == avoid && bag.size() > 1) {
      // Pick uniformly among the other indices when a cycle just restarted.
      i = (i + 1 + rng.nextInt(bag.size() - 1)) % bag.size();
    }
    return bag.remove(i);
  }

  private int seat(Settings config) {
    int n = config.players();
    if (!config.position().equals("Random"))
      return List.of(Settings.positions(n)).indexOf(config.position());
    var bag = r.seats.computeIfAbsent(n, k -> new ArrayList<>());
    if (bag.isEmpty()) for (int i = 0; i < n; i++) bag.add(i);
    int next = draw(bag, r.last.getOrDefault(n, -1));
    r.last.put(n, next);
    return next;
  }

  Hand deal(Settings s, PlayerModel model, double aggression, double folds) {
    return deal(s, model, aggression, folds, new TableReads());
  }

  Hand deal(Settings s, PlayerModel model, double aggression, double folds, TableReads reads) {
    s.validate();
    int n = s.players(), hero = seat(s);
    boolean drill = s.mode().equals("Drill");
    int round = drill ? List.of(Settings.STREETS).indexOf(s.street()) : 0;
    if (round < 0) {
      // A fresh street in each four-deal cycle, with no repeat across boundaries.
      round = draw(r.streets, r.lastStreet, 0, 1, 2, 3);
      r.lastStreet = round;
    }
    String spot = s.spot();
    if (drill && spot.equals("Random")) {
      int pressure = draw(r.actions, -1, 0, 0, 0, 0, 1, 1, 1, 1, 1, 2);
      spot = pressure == 0 ? "Unopened" : pressure == 2 && round == 0 ? "3-bet" : "Facing bet";
    }
    int mask = (1 << n) - 1;
    // A six-seat cash table very rarely reaches a six-way river. A pinned field,
    // a custom pot, or individually specified opponents keep every requested seat.
    if (drill && round > 0 && !s.allLive() && s.seats().isEmpty() && s.potBefore() == 0 && n > 2) {
      int target =
          min(
              n,
              switch (rng.nextInt(10)) {
                case 0 -> 4;
                case 1, 2, 3 -> 3;
                default -> 2;
              });
      mask = 1 << hero;
      while (Integer.bitCount(mask) < target) mask |= 1 << rng.nextInt(n);
    }
    String hole = s.hole(), board = s.board();
    if (!s.natural() && hole.isEmpty() && board.isEmpty()) {
      var bag = r.targets.computeIfAbsent(round, k -> new ArrayList<>());
      int target =
          round == 3
              ? draw(bag, -1, 0, 0, 0, 2, 2, 2, 2, 3, 3, 3)
              : draw(bag, -1, 0, 0, 1, 1, 1, 2, 2, 2, 3, 3);
      int[] deck = Cards.remaining();
      int[] visible = new int[round == 0 ? 0 : round + 2];
      for (int i = 0; i < 250; i++) {
        Cards.shuffle(deck, visible.length + 2, rng);
        System.arraycopy(deck, 2, visible, 0, visible.length);
        if (classify(deck[0], deck[1], visible).ordinal() == target) {
          hole = Cards.name(deck[0]) + " " + Cards.name(deck[1]);
          board = String.join(" ", Cards.names(visible));
          break;
        }
      }
    }
    Settings chosen =
        new Settings(
            s.mode(),
            n,
            Settings.positions(n)[hero],
            s.depth(),
            s.opponentDepth(),
            s.profile(),
            Settings.STREETS[round],
            spot,
            hole,
            board,
            s.tolerance(),
            s.exploit(),
            s.deep(),
            s.seats(),
            s.potBefore(),
            s.facingSize(),
            s.natural(),
            s.allLive());
    Hand hand = new Hand(chosen, rng.nextLong(), aggression, folds, model, mask, reads);
    // Keep the player's choices, not this deal's cards and position, for Next.
    hand.settings = s;
    return hand;
  }

  /** Mutually exclusive curriculum bands. Preflop uses the existing heads-up strength table. */
  static Type classify(int a, int b, int[] board) {
    if (board.length == 0) {
      double eq = Ranges.Opening.TABLE[Ranges.pair(a, b)];
      return eq < .46 ? Type.MISS : eq < .525 ? Type.DRAW : eq < .60 ? Type.PAIR : Type.VALUE;
    }
    int ranks = 0, matched = 0, top = -1;
    for (int c : board) {
      int bit = 1 << (c / 4);
      if ((ranks & bit) != 0) matched |= bit;
      ranks |= bit;
      top = max(top, c / 4);
    }
    int x = a / 4, y = b / 4, held = (1 << x) | (1 << y);
    int category = Cards.score(a, b, board) >>> 20;
    boolean made = x == y || (ranks & held) != 0;
    boolean trips = (matched & held) != 0 || x == y && (ranks & held) != 0;
    if (category >= 4
        || trips
        || x != y && Integer.bitCount(ranks & held) == 2
        || x == y && x > top
        || (x == top && y >= 9)
        || (y == top && x >= 9)) return Type.VALUE;
    var draw = HandReading.draws(a, b, board);
    if (draw.flush() || draw.ranks() >= 2 || draw.ranks() == 1 && max(x, y) > top) return Type.DRAW;
    return made ? Type.PAIR : Type.MISS;
  }
}
