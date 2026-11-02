package io.nolimit;

import static java.lang.Math.*;

import java.util.*;

/**
 * Constructs the selected decision by playing the current street through Hand's betting rules.
 * Earlier postflop investments are an explicit synthetic pot.
 */
final class DrillDealer {
  private final Hand h;
  private final int n, hero;
  private final boolean varied;
  private final SplittableRandom rng;

  DrillDealer(Hand h, SplittableRandom rng, int mask) {
    this.h = h;
    this.rng = rng;
    this.hero = h.hero;
    this.n = h.seats.length;
    this.varied = mask != -1;
    Settings config = h.settings;
    int round =
        config.street().equals("Random")
            ? rng.nextInt(4)
            : List.of(Settings.STREETS).indexOf(config.street());
    String spot = config.spot();
    if (spot.equals("Random")) spot = rng.nextBoolean() ? "Facing bet" : "Unopened";
    h.round = round;
    if (round == 0) preflop(spot);
    else postflop(spot, mask);
    if (h.done || h.turn != hero || h.round != round || !h.seats[hero].ready())
      throw new IllegalStateException("Drill did not reach the requested decision");
  }

  private void play(String action, int total) {
    h.act(action, total);
    h.advance(false);
  }

  private void until(int target, boolean fold) {
    for (int i = 0; h.turn != target; i++) {
      if (i >= n || h.done) throw new IllegalStateException("Unable to reach the next actor");
      int cost = h.owed(h.seats[h.turn]);
      play(cost == 0 ? "Check" : fold ? "Fold" : "Call", 0);
    }
  }

  private void preflop(String spot) {
    h.postBlinds();
    if (h.settings.pushFold()) {
      if (hero == 1) play("Raise", h.seats[0].initial);
      return;
    }
    int first = h.turn, bb = h.bigBlind(), before = (hero + n - 1) % n;
    if (spot.equals("Unopened")) {
      if (hero == bb) {
        until(before, true);
        play("Call", 0);
      }
      until(hero, true);
      return;
    }
    if (spot.equals("3-bet")) {
      // The big blind can face a limp-reraise. Other seats open first.
      if (hero == bb) {
        until(before, true);
        play("Call", 0);
      }
      until(hero, true);
      play("Raise", 25);
      int threeBettor = hero == bb ? before : bb;
      until(threeBettor, true);
      int effective = min(h.seats[hero].initial, h.seats[threeBettor].initial);
      int target =
          effective <= 120 ? effective : varied ? new int[] {75, 85, 95}[rng.nextInt(3)] : 75;
      play("Raise", target);
      until(hero, true);
      return;
    }
    if (first == hero) play("Call", 0);
    until(before, true);
    int open = varied ? new int[] {20, 22, 25, 25, 30}[rng.nextInt(5)] : 25;
    play("Raise", open);
    until(hero, true);
    if (spot.equals("4-bet")) {
      int effective = min(h.seats[hero].initial, h.seats[before].initial);
      int threeBet = min(effective / 2, 3 * open);
      play("Raise", threeBet);
      until(before, true);
      play("Raise", min(effective, max(2 * threeBet - open, (int) round(2.35 * threeBet))));
      until(hero, true);
    }
  }

  private void postflop(String spot, int mask) {
    int previous =
        switch (h.round) {
          case 1 -> 25;
          case 2 -> 35;
          default -> 45;
        };
    int custom = h.settings.potBefore();
    for (int i = 0; i < n; i++) {
      var seat = h.seats[i];
      if ((mask & (1 << i)) == 0) {
        seat.folded = true;
        seat.pending = false;
        seat.label = "Fold";
        if (i == 1 || i == 2) seat.put(i == 1 ? 5 : 10);
      } else seat.put(custom == 0 ? previous : custom / n + (i < custom % n ? 1 : 0));
      seat.street = 0;
    }
    h.turn = 1;
    h.log.add(Settings.STREETS[h.round] + " · " + String.join(" ", Cards.names(h.board())));
    h.log.add("Starting pot · " + Hand.bb(h.pot()) + " BB");
    h.advance(false);
    if (spot.equals("Unopened")) {
      until(hero, false);
      return;
    }
    int villain = hero;
    do {
      villain = (villain + n - 1) % n;
    } while (h.seats[villain].folded);
    int cap =
        Arrays.stream(h.seats).filter(Hand.Seat::ready).mapToInt(s -> s.stack).min().orElseThrow();
    int pot = h.pot();
    if (spot.equals("Facing bet")) {
      double fraction =
          varied ? new double[] {.25, 1. / 3, 1. / 3, .5, .5, 2. / 3, .75, 1}[rng.nextInt(8)] : .5;
      int wager =
          custom > 0 ? h.settings.facingSize() : min(cap, max(10, (int) round(pot * fraction)));
      until(villain, false);
      play("Bet", wager);
    } else {
      // Leave enough for a full legal raise at every intermediate decision.
      int steps = spot.equals("3-bet") ? 3 : 4;
      int unit = max(10, min(pot / 3, cap / (steps == 3 ? 6 : 13)));
      int[] totals =
          steps == 3
              ? new int[] {unit, min(3 * unit, cap / 2), cap}
              : new int[] {unit, 2 * unit, min(5 * unit, (cap + 2 * unit) / 2), cap};
      totals[steps - 1] = min(cap, (int) round(2.4 * totals[steps - 2]));
      for (int i = 0; i < steps; i++) {
        int actor = (steps - i) % 2 == 1 ? villain : hero;
        until(actor, false);
        play(i == 0 ? "Bet" : "Raise", totals[i]);
      }
    }
    until(hero, false);
  }
}
