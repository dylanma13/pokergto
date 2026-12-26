package io.nolimit;

/** Compare coach choices on deterministic samples, independent of player decisions. */
public class MixBenchmark {
  public static void main(String[] args) {
    System.out.println("mode,index,position,street,live,pressure,band,best");
    for (String mode : new String[] {"previous", "balanced", "flop", "natural"}) {
      var r = new DealMixer.Rotation();
      boolean fixed = mode.equals("previous") || mode.equals("flop");
      var s =
          new Settings(
              "Drill",
              6,
              mode.equals("previous") ? "BTN" : "Random",
              100,
              100,
              "Mixed",
              fixed ? "Flop" : "Random",
              fixed ? "Facing bet" : "Random",
              "",
              "",
              10,
              false,
              false,
              null,
              0,
              0,
              mode.equals("natural"),
              false);
      for (int i = 0; i < 180; i++) {
        long seed = 94173 + i;
        Hand h =
            mode.equals("previous")
                ? new Hand(s, seed, .3, .3)
                : new DealMixer(r, seed).deal(s, new PlayerModel(), .3, .3);
        var hero = h.seats[h.hero];
        boolean pressure = h.owed(hero) > 0;
        var result = Coach.grade(h, pressure ? "Call" : "Check", 0);
        System.out.println(
            mode
                + ","
                + i
                + ","
                + hero.pos
                + ","
                + Settings.STREETS[h.round]
                + ","
                + h.live()
                + ","
                + pressure
                + ","
                + DealMixer.classify(hero.cards[0], hero.cards[1], h.board())
                + ","
                + result.best().action());
      }
    }
  }
}
