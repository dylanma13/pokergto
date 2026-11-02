package io.nolimit;

import static io.nolimit.Settings.*;
import static java.lang.Math.*;

import java.util.*;

/** Server-side mutable hand. Chip amounts are integer tenths of a big blind. */
public class Hand {
  public static class Seat {
    public String pos, profile, label = "";
    public int[] cards;
    public int stack, initial, paid, street, actedAt = -1, won;
    public boolean folded, pending = true;

    void put(int amount) {
      if (amount < 0 || amount > stack) throw new IllegalArgumentException("Invalid contribution.");
      stack -= amount;
      street += amount;
      paid += amount;
    }

    boolean ready() {
      return !folded && stack > 0;
    }
  }

  public Settings settings;
  public String id = UUID.randomUUID().toString(), result = "";
  public Seat[] seats;
  public int hero, round, turn, price, lastRaise = 10, step, potAtEnd;
  public int[] runout;
  public boolean done, showdown;
  public List<String> log = new ArrayList<>();
  public double aggression, foldRate;
  public long seed;

  public record Event(int seat, int round, String move, int price, int amount, int pot) {}

  public List<Event> actions = new ArrayList<>();
  public transient TableReads reads = new TableReads();
  public transient PlayerModel model = new PlayerModel();
  public boolean replay;
  // A single-decision retry of a full hand retains its original range assumptions.
  public boolean fromHand;
  public int raises;

  public Hand() {} // for saved decisions

  Hand(Settings config, long seed, double aggression, double foldRate) {
    this(config, seed, aggression, foldRate, new PlayerModel());
  }

  Hand(Settings config, long seed, double aggression, double foldRate, PlayerModel prior) {
    this(config, seed, aggression, foldRate, prior, -1);
  }

  Hand(
      Settings config,
      long seed,
      double aggression,
      double foldRate,
      PlayerModel prior,
      int activeMask) {
    this(config, seed, aggression, foldRate, prior, activeMask, new TableReads());
  }

  Hand(
      Settings config,
      long seed,
      double aggression,
      double foldRate,
      PlayerModel prior,
      int activeMask,
      TableReads reads) {
    this.reads = reads;
    config.validate();
    model = prior;
    this.aggression = aggression;
    this.foldRate = foldRate;
    this.seed = seed;
    settings = config;
    var rng = new SplittableRandom(seed);
    int n = config.players();
    seats = new Seat[n];
    String[] positions = positions(n);
    hero =
        config.position().equals("Random")
            ? rng.nextInt(n)
            : List.of(positions).indexOf(config.position());
    int[] known = Cards.parse(config.hole()), community = Cards.parse(config.board());
    int[] deck = Cards.remaining(known, community);
    Cards.shuffle(deck, deck.length, rng);
    int index = 0;
    for (int i = 0; i < n; i++) {
      Seat s = seats[i] = new Seat();
      s.pos = positions[i];
      SeatConfig custom = config.seats().get(s.pos);
      String style = custom == null ? config.profile() : custom.profile();
      int otherDepth = custom == null ? config.opponentDepth() : custom.depth();
      s.profile =
          i == hero
              ? "You"
              : style.equals("Mixed") ? PROFILES.get(rng.nextInt(PROFILES.size())) : style;
      int depth = otherDepth == 0 ? DEPTHS.get(rng.nextInt(DEPTHS.size())) : otherDepth;
      s.stack = s.initial = 10 * (i == hero ? config.depth() : depth);
      s.cards = i == hero && known.length == 2 ? known : new int[] {deck[index++], deck[index++]};
    }
    runout = Arrays.copyOf(community, 5);
    for (int i = community.length; i < 5; i++) runout[i] = deck[index++];
    if (config.mode().equals("Drill")) new DrillDealer(this, rng, activeMask);
    else {
      postBlinds();
      advance();
    }
  }

  void postBlinds() {
    int small = bigBlind() - 1;
    seats[small].put(5);
    seats[small + 1].put(10);
    price = 10;
    turn = (small + 2) % seats.length;
    log.add("Preflop · Blinds 0.5 / 1 BB");
  }

  int[] board() {
    return Arrays.copyOf(runout, round == 0 ? 0 : round + 2);
  }

  int live() {
    return (int) Arrays.stream(seats).filter(s -> !s.folded).count();
  }

  int pot() {
    return Arrays.stream(seats).mapToInt(s -> s.paid).sum();
  }

  // A short stack cannot win commitments above its own all-in level.
  int contestable(Seat seat) {
    return Arrays.stream(seats).mapToInt(s -> min(s.paid, seat.paid + seat.stack)).sum();
  }

  int owed(Seat s) {
    return min(s.stack, price - s.street);
  }

  int cap(Seat s) {
    int other =
        Arrays.stream(seats)
            .filter(o -> o != s && !o.folded)
            .mapToInt(o -> o.street + o.stack)
            .max()
            .orElse(0);
    return min(s.stack, other - s.street);
  }

  int minCost(Seat s) {
    return min(s.stack, price == 0 ? 10 : price + lastRaise - s.street);
  }

  boolean canRaise(Seat s) {
    return (s.actedAt < 0 || price - s.actedAt >= lastRaise)
        && cap(s) > owed(s)
        && Arrays.stream(seats).anyMatch(o -> o != s && o.ready());
  }

  static String bb(int amount) {
    return amount % 10 == 0 ? "" + amount / 10 : "" + amount / 10.0;
  }

  /** Cost includes the call. UI sends the final street total for raises. */
  void act(String action, int total) {
    Seat s = seats[turn];
    int due = owed(s);
    int originalPot = pot(), before = s.street;
    switch (action) {
      case "Fold" -> {
        if (due == 0) throw new IllegalArgumentException("You can check for free.");
        s.folded = true;
        s.label = "Fold";
      }
      case "Check", "Call" -> {
        if ((due == 0) != action.equals("Check"))
          throw new IllegalArgumentException("Price changed.");
        s.put(due);
        s.label = due == 0 ? "Check" : "Call " + bb(due);
      }
      case "Raise", "Bet" -> {
        int cost = total - s.street;
        if ((price == 0) != action.equals("Bet")
            || !canRaise(s)
            || cost < minCost(s)
            || cost > s.stack) throw new IllegalArgumentException("Choose a legal bet size.");
        raises++;
        int raise = total - price;
        if (raise >= lastRaise) lastRaise = raise;
        s.put(cost);
        price = total;
        s.label = action + " " + bb(total);
        for (Seat o : seats) if (o.ready() && o.street < price) o.pending = true;
      }
      default -> throw new IllegalArgumentException("Unknown action.");
    }
    actions.add(new Event(turn, round, action, due, s.street - before, originalPot));
    if (s.stack == 0) s.label += " · All-in";
    s.pending = false;
    s.actedAt = price;
    log.add(s.pos + " · " + s.label);
    turn = (turn + 1) % seats.length;
    step++;
  }

  void advance() {
    advance(true);
  }

  void advance(boolean playBots) {
    while (!done) {
      if (live() == 1) {
        finish(false);
        break;
      }
      if (playBots && seats[hero].folded) {
        done = true;
        result = "You folded · −" + bb(seats[hero].paid) + " BB";
        break;
      }
      int ready = 0, next = -1;
      for (int k = 0; k < seats.length; k++) {
        int i = (turn + k) % seats.length;
        if (seats[i].ready()) {
          ready++;
          if (next < 0 && seats[i].pending) next = i;
        }
      }
      if (next < 0 || (ready == 1 && owed(seats[next]) == 0)) {
        if (round == 3 || ready <= 1) {
          round = 3;
          finish(true);
          break;
        }
        round++;
        raises = 0;
        price = 0;
        lastRaise = 10;
        turn = 1;
        for (Seat s : seats) {
          s.street = 0;
          s.actedAt = -1;
          s.label = s.folded ? "Fold" : "";
          s.pending = s.ready();
        }
        log.add(STREETS[round] + " · " + String.join(" ", Cards.names(board())));
      } else {
        turn = next;
        if (!playBots || turn == hero) break;
        OpponentPolicy.act(this);
      }
    }
  }

  int bigBlind() {
    return seats.length == 2 ? 1 : 2;
  }

  /** Slice commitments at each all-in threshold. Odd chips go clockwise left of BTN. */
  void finish(boolean reveal) {
    done = true;
    showdown = reveal;
    potAtEnd = pot();
    int previous = 0;
    for (int level : Arrays.stream(seats).mapToInt(s -> s.paid).distinct().sorted().toArray()) {
      int chips = 0, best = -1;
      var winners = new ArrayList<Seat>();
      for (int k = 1; k <= seats.length; k++) {
        Seat s = seats[k % seats.length];
        if (s.paid < level) continue;
        chips += level - previous;
        if (s.folded) continue;
        int score = reveal ? Cards.score(s.cards[0], s.cards[1], runout) : 0;
        if (score > best) {
          best = score;
          winners.clear();
        }
        if (score == best) winners.add(s);
      }
      if (!winners.isEmpty()) {
        int remainder = chips % winners.size();
        for (Seat s : winners) s.won += chips / winners.size() + (remainder-- > 0 ? 1 : 0);
      }
      previous = level;
    }
    for (Seat s : seats) {
      s.stack += s.won;
      if (s.won > 0) log.add(s.pos + " · Collected " + bb(s.won) + " BB");
    }
    Seat h = seats[hero];
    int net = h.won - h.paid;
    result =
        (reveal
                ? Cards.CLASSES[Cards.score(h.cards[0], h.cards[1], runout) >>> 20]
                : "Won uncontested")
            + " · "
            + (net > 0 ? "+" : "")
            + bb(net)
            + " BB";
  }
}
