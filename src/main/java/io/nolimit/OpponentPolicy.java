package io.nolimit;

import static java.lang.Math.*;

import java.util.SplittableRandom;

/** Style affects selection, risk, value thresholds, bluffs and sizing separately. */
final class OpponentPolicy {
  record Style(double entry, double cushion, double bluff, double attack, double size) {}

  record Decision(double fold, double raise, int target) {}

  static Style style(String profile) {
    return switch (profile) {
      case "Nit" -> new Style(.075, .095, .018, .57, .62);
      case "TAG" -> new Style(.025, .032, .085, .80, .66);
      case "LAG" -> new Style(-.045, -.012, .22, .88, .79);
      case "Maniac" -> new Style(-.10, -.085, .43, .94, .99);
      case "Calling station" -> new Style(-.088, -.13, .007, .19, .45);
      case "Recreational" -> new Style(-.032, -.04, .13, .49, .50);
      default -> new Style(0, 0, .10, .71, .67);
    };
  }

  static void act(Hand h) {
    var bot = h.seats[h.turn];
    var random = new SplittableRandom(h.seed + h.step * 9137L);
    double roll = random.nextDouble();
    // Keep the baseline opponent independent of the user's model.
    if (bot.profile.equals("GTO")) {
      var options = Coach.botOptions(h, bot);
      for (var option : options) {
        if ((roll -= option.frequency()) <= 0 || option == options.getLast()) {
          h.act(option.action(), option.total());
          return;
        }
      }
    }
    var ranges = Ranges.forOpponent(h);
    var d = decide(h, equity(h, ranges), random);
    if (roll < d.fold) h.act("Fold", 0);
    else if (roll < d.fold + d.raise) h.act(h.price == 0 ? "Bet" : "Raise", d.target);
    else h.act(h.owed(bot) > 0 ? "Call" : "Check", 0);
  }

  // Sample all *other* hands from public action histories. Never inspect their cards or the runout.
  static double equity(Hand h, Ranges ranges) {
    var bot = h.seats[h.turn];
    int pair = Ranges.pair(bot.cards[0], bot.cards[1]);
    if (h.round == 0 && h.raises == 0) return ranges.strength[pair];
    if (h.live() == 3 && (h.round >= 2 || AllIn.applies(h)))
      return ThreeWay.count(bot.cards, ranges).equity().weighted();
    if (h.live() == 2 && (h.round == 0 || h.round == 3 || AllIn.applies(h))) {
      int other = ranges.actors[0] == h.turn ? ranges.actors[1] : ranges.actors[0];
      return AllIn.measure(bot.cards, h.board(), ranges.seats[other]).weighted();
    }
    var random = new SplittableRandom(31L * pair + 107L * h.pot() + ranges.dead);
    int[] board = new int[5], hands = new int[h.seats.length];
    int samples = h.owed(bot) >= bot.stack * .5 ? 1200 : 512;
    double sum = 0, mass = 0;
    ranges.resetOrder();
    for (int k = 0; k < samples; k++) {
      double weight = ranges.deal(random, pair, hands, board);
      mass += weight;
      int score = Cards.score(bot.cards[0], bot.cards[1], board);
      int ties = 1;
      for (int seat : ranges.actors)
        if (seat != h.turn) {
          int p = hands[seat], rank = Cards.score(p / 52, p % 52, board);
          if (rank > score) {
            ties = 0;
            break;
          }
          if (rank == score) ties++;
        }
      if (ties > 0) sum += weight / ties;
    }
    return sum / mass;
  }

  static Decision decide(Hand h, double eq, SplittableRandom random) {
    var bot = h.seats[h.turn];
    var style = style(bot.profile);
    boolean unopened = h.round == 0 && h.raises == 0;
    boolean late = bot.pos.equals("BTN") || bot.pos.equals("CO");
    int due = h.owed(bot), pot = h.contestable(bot), live = h.live();
    double price = due / (double) (pot + due);
    double risk = due / (double) bot.stack;
    var offer = BetSizing.choose(h, style, eq, random);
    double forecast = offer.folds();
    double confidence = h.model.confidence();
    // An all-in leaves the human no further moves, but the ranges still
    // reflect previous aggression at this street and these stakes.
    int aggressor = -1;
    for (var e : h.actions)
      if (e.round() == h.round && (e.move().equals("Raise") || e.move().equals("Bet")))
        aggressor = e.seat();
    double aggression = h.reads.aggression(h.round, h.aggression);
    if (due > pot * .5 || risk >= .8) aggression += h.reads.overbetAdjustment(h.round);
    double adjustment = aggressor == h.hero ? confidence * (aggression - .30) * .18 : 0;
    double opening = Ranges.Opening.TABLE[Ranges.pair(bot.cards[0], bot.cards[1])];
    double entry = .475 + .011 * max(0, live - 2) + style.entry - (late ? .034 : 0);
    double exposure = h.round == 0 ? min(1., due / 300.) : 1.;
    double cushion = style.cushion * (.62 + .75 * risk) * (.48 + .52 * exposure);
    double need = price + cushion + (h.round < 3 ? .034 * (1 - risk) : 0) - adjustment;
    double play = due == 0 ? 1 : Ranges.sigmoid((eq - need) * (risk > .5 ? 43 : 29));
    if (due > 0 && h.round == 0) {
      double threshold =
          entry
              + (unopened ? 0 : .027 + .075 * min(1, risk * 3) * exposure)
              - (bot.pos.equals("BB") ? .072 * (1 - risk) : 0);
      play *= Ranges.sigmoid((opening - threshold) * 44);
      if (bot.cards[0] / 4 == bot.cards[1] / 4
          && (bot.cards[0] / 4 == 12 || bot.cards[0] / 4 == 11 && live == 2)) play = 1;
    }
    if (eq > .94 || (h.round == 3 && live == 2 && abs(eq - .5) < 1e-8 && rangesChop(h))) play = 1;
    double value =
        unopened
            ? Ranges.sigmoid(45 * (opening - entry - .02))
            : Ranges.sigmoid(22 * (eq - max(1. / live + .12, price + .20) - style.entry));
    double draw = 0;
    if (h.round == 1 || h.round == 2)
      draw = min(1., HandReading.draws(bot.cards[0], bot.cards[1], h.board()).cards() / 9.);
    double bluff =
        style.bluff
            * clamp(1 + 2.75 * (forecast - .30), .12, 2.5)
            * (1 + .65 * draw)
            * pow(.65, live - 2)
            * (1 - risk);
    // Less incentive to bluff when the predicted response is often a raise.
    bluff *= 1 - .72 * offer.raises();
    if (h.round == 0 && !unopened) bluff *= .55;
    if (unopened && bot.profile.equals("Calling station")) value *= .8;
    double attack = style.attack * value + bluff * (1 - value);
    if (!unopened && h.round > 0) attack += .28 * value * (.30 - forecast);
    double raise = h.canRaise(bot) ? play * clamp(attack, 0., .98) : 0;
    return new Decision(1 - play, raise, offer.total());
  }

  private static boolean rangesChop(Hand h) {
    int[] board = h.board();
    int rank = Cards.score(board[0], board[1], java.util.Arrays.copyOfRange(board, 2, 5));
    int[] remaining = Cards.remaining(board);
    for (int a : remaining)
      for (int b : remaining) if (a > b && Cards.score(a, b, board) > rank) return false;
    return true;
  }
}
