package io.nolimit;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class PracticeTest {
  private Hand drill(int players, String position, int depth, String street, String action) {
    var s =
        new Settings("Drill", players, position, depth, depth, "GTO", street, action, "", "", 10);
    return new Hand(s, 17, .30, .30);
  }

  @Test
  void everyConstructedStreetUsesLegalContributions() {
    for (int n = 2; n <= 9; n++)
      for (String pos : Settings.positions(n))
        for (int depth : new int[] {10, 100, 500})
          for (String street : Settings.STREETS)
            for (String action : List.of("Unopened", "Facing bet", "3-bet", "4-bet")) {
              var h = drill(n, pos, depth, street, action);
              assertFalse(h.done);
              assertEquals(h.hero, h.turn);
              assertEquals(pos, h.seats[h.hero].pos);
              assertEquals(street, Settings.STREETS[h.round]);
              assertTrue(h.live() >= 2);
              if (!action.equals("Unopened")) assertTrue(h.owed(h.seats[h.hero]) > 0);
              for (var s : h.seats) {
                assertEquals(s.initial, s.paid + s.stack);
                assertTrue(s.paid >= s.street && s.stack >= 0);
              }
              var tree = new TreeState(h);
              assertEquals(h.owed(h.seats[h.hero]), tree.due());
              assertEquals(h.canRaise(h.seats[h.hero]), tree.canRaise());
            }
  }

  @Test
  void closingRaiseHistoriesKeepTheBlindsAndActualDeadMoney() {
    Hand three = drill(6, "CO", 100, "Preflop", "3-bet");
    assertEquals(105, three.pot()); // CO 2.5, BB 7.5, folded small blind 0.5
    assertEquals(2, three.live());
    assertEquals(50, three.owed(three.seats[three.hero]));
    assertEquals(50, three.lastRaise);
    assertEquals(2, three.raises);
    var shortStack = drill(6, "CO", 10, "Preflop", "3-bet");
    assertTrue(shortStack.seats[shortStack.bigBlind()].stack == 0);
    assertFalse(shortStack.canRaise(shortStack.seats[shortStack.hero]));
    Hand four = drill(6, "BTN", 100, "Preflop", "4-bet");
    assertEquals(3, four.raises);
    assertEquals(2, four.live());
    assertEquals(75, four.seats[four.hero].street);
    assertEquals(4, drill(6, "CO", 10, "River", "4-bet").raises);
  }

  @Test
  void contextLearnsLocallyAndReactsToAStyleChange() {
    var h = drill(2, "BTN", 100, "Turn", "Facing bet");
    var hero = h.seats[h.hero];
    int due = h.owed(hero), pot = h.pot();
    for (int i = 0; i < 50; i++) h.reads.observe(h, "Fold", 0);
    double forecast = h.reads.foldsAt(2, due, pot, hero.stack, .30);
    assertTrue(forecast > .7);
    assertEquals(.3, h.reads.foldsAt(3, due, pot, hero.stack, .3), 1e-12);
    assertEquals(.3, h.reads.foldsAt(2, hero.stack, pot, hero.stack, .3), 1e-12);
    for (int i = 0; i < 32; i++) h.reads.observe(h, "Call", 0);
    assertTrue(h.reads.foldsAt(2, due, pot, hero.stack, .30) < .25);
    var row = h.reads.summary().getFirst();
    assertEquals(82, row.faced());
    assertEquals(50, row.folded());
    assertTrue(row.recentFold() < .2);
    var check = drill(2, "BTN", 100, "Turn", "Unopened");
    for (int i = 0; i < 100; i++) check.reads.observe(check, "Check", 0);
    assertTrue(check.reads.summary().isEmpty());
  }

  @Test
  void deepFlopIntegratesBothOrdersAndHasNoFutureInformation() {
    Hand h =
        new Hand(
            new Settings(
                "Drill",
                2,
                "BB",
                100,
                100,
                "Nit",
                "Flop",
                "Facing bet",
                "As Js",
                "Qs 7h Ts",
                10,
                false,
                true),
            8,
            .3,
            .3);
    var hero = h.seats[h.hero];
    var range = new Ranges(h, h.hero, false);
    var share = AllIn.measure(hero.cards, h.board(), range.seats[0]);
    var report = Coach.grade(h, "Call", 0);
    assertEquals(2 * share.count(), report.analysis().rollouts());
    assertEquals(2140380, report.samples());
    assertEquals(share.weighted(), report.analysis().rangeEquity(), 1e-10);
    assertTrue(report.analysis().enumerated());
    assertEquals(1, report.options().stream().mapToDouble(Coach.Option::frequency).sum(), 1e-10);
    for (var option : report.options()) {
      assertEquals(0, option.stderr());
      assertTrue(Double.isFinite(option.ev()));
    }
    h.runout[3] = h.runout[4] = -1;
    h.seats[0].cards = null;
    assertEquals(report, Coach.grade(h, "Call", 0));
  }
}
