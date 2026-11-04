package io.nolimit;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

class ParallelTest {
  @Test
  void gtoBotUsesOwnCardsForClosingCall() {
    var h =
        new Hand(
            new Settings("Hand", 2, "BTN", 100, 100, "GTO", "Random", "Random", "", "", 10),
            11,
            .3,
            .3);
    h.seats[1].cards = Cards.parse("As Ks");
    h.runout = Cards.parse("Js Qs Ts 2d 7d");
    h.act("Call", 0);
    h.advance(false);
    h.act("Check", 0);
    h.advance(false);
    h.act("Check", 0);
    h.advance(false);
    h.act("Bet", 990);
    h.advance(false);
    assertEquals(1, h.turn);
    h.seats[h.hero].cards = null;
    assertTrue(AllIn.applies(h));
    var options = Coach.botOptions(h, h.seats[1]);
    assertEquals(
        1,
        options.stream()
            .filter(o -> o.action().equals("Call"))
            .findFirst()
            .orElseThrow()
            .frequency());
  }

  @Test
  void reproducibleUnderConcurrentRequests() throws Exception {
    var h = SolverAudit.spot("Turn", "Ks 7h 8c Ad");
    try (var requests = Executors.newFixedThreadPool(3)) {
      List<Future<Coach.Report>> reports = new ArrayList<>();
      for (int i = 0; i < 3; i++) reports.add(requests.submit(() -> Coach.grade(h, "Call", 0)));
      var first = reports.getFirst().get(30, TimeUnit.SECONDS);
      for (var report : reports) assertEquals(first, report.get(30, TimeUnit.SECONDS));
      var trace = first.analysis().checkpoints();
      assertEquals(4, trace.size());
      assertEquals(24000, trace.getLast().iterations());
      for (var point : trace)
        assertEquals(1, point.fold() + point.passive() + point.raise(), 1e-12);
      var line =
          first.options().stream().filter(o -> o.action().equals("Fold")).findFirst().orElseThrow();
      assertEquals(line.frequency(), trace.getLast().fold(), 1e-12);
    }
  }

  @Test
  void deepRiverRetainsBestMeasuredStrategy() {
    Hand h = SolverAudit.spot("River", "Ks 7h 8c Ad 2s");
    var standard = Coach.grade(h, "Call", 0).analysis();
    h.settings = h.settings.deeper();
    var deep = Coach.grade(h, "Call", 0).analysis();
    var trace = deep.checkpoints();
    assertEquals(standard.checkpoints(), trace.subList(0, 4));
    assertEquals(
        trace.stream().mapToDouble(GameSearch.Checkpoint::gap).min().orElseThrow(),
        deep.nashConv());
    assertTrue(deep.nashConv() < standard.nashConv());
    assertTrue(deep.nashConv() < .01);
  }

  @Test
  void nitCallsPremiumAndFoldsTrashWithoutReadingTheHumanHand() {
    Hand h = SolverAudit.shove(100);
    var bot = h.seats[h.turn];
    var ranges = new Ranges(h, h.turn, true);
    bot.cards = Cards.parse("Ac Ad");
    double eq = OpponentPolicy.equity(h, ranges);
    assertEquals(0, OpponentPolicy.decide(h, eq, new SplittableRandom(1)).fold());
    bot.cards = Cards.parse("7c 2d");
    double weak = OpponentPolicy.equity(h, ranges);
    assertTrue(OpponentPolicy.decide(h, weak, new SplittableRandom(1)).fold() > .99);
    h.seats[h.hero].cards = null;
    Arrays.fill(h.runout, -1);
    assertEquals(weak, OpponentPolicy.equity(h, new Ranges(h, h.turn, true)));
  }

  @Test
  void learnedFoldsIncreaseBluffsAndAggressionWidensCalls() {
    var h =
        new Hand(
            new Settings("Hand", 2, "BTN", 100, 100, "LAG", "Random", "Random", "", "", 10),
            17,
            .3,
            .3);
    h.act("Call", 0);
    var bot = h.seats[h.turn];
    bot.cards = Cards.parse("3c 7d");
    var folds = new PlayerModel();
    var station = new PlayerModel();
    var x = PlayerModel.features(h, h.hero, 15, 35);
    x[10] = 1. / 3;
    for (int i = 0; i < 160; i++) {
      folds.observe(x, 0, folds.predict(x, true));
      station.observe(x, 1, station.predict(x, true));
    }
    h.model = folds;
    double bluff = OpponentPolicy.decide(h, .31, new SplittableRandom(1)).raise();
    h.model = station;
    double deterred = OpponentPolicy.decide(h, .31, new SplittableRandom(1)).raise();
    assertTrue(bluff > deterred + .20);
    var jam = SolverAudit.shove(100);
    jam.model = station;
    jam.seats[1].cards = Cards.parse("Jh Jd");
    jam.aggression = .05;
    double cautious = OpponentPolicy.decide(jam, .57, new SplittableRandom(1)).fold();
    double initial = OpponentPolicy.equity(jam, Ranges.forOpponent(jam));
    jam.aggression = .75;
    double widened = OpponentPolicy.equity(jam, Ranges.forOpponent(jam));
    assertTrue(widened > initial + .08);
    assertEquals(initial, OpponentPolicy.equity(jam, new Ranges(jam, jam.turn, true)));
    assertTrue(OpponentPolicy.decide(jam, .57, new SplittableRandom(1)).fold() < cautious - .15);
  }

  @Test
  void stylesRespondDifferentlyToStackDepth() {
    var deep = SolverAudit.response(100);
    var shortStack = SolverAudit.response(10);
    assertTrue(deep.get("Nit") > .93);
    assertTrue(deep.get("Nit") > deep.get("Calling station") + .1);
    assertTrue(deep.get("Nit") > shortStack.get("Nit") + .03);
    assertTrue(shortStack.get("Nit") > shortStack.get("TAG"));
    assertTrue(shortStack.get("TAG") > shortStack.get("LAG"));
    assertTrue(shortStack.get("LAG") > shortStack.get("Maniac"));
  }
}
