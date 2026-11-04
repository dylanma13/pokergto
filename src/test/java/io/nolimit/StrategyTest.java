package io.nolimit;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class StrategyTest {
  static HandReading.Draw draw(String hole, String board) {
    int[] h = Cards.parse(hole);
    return HandReading.draws(h[0], h[1], Cards.parse(board));
  }

  @Test
  void openEndsInternalGapsAndPairCanCoexist() {
    var d = draw("2c Jd", "2h 9c Ts Qh");
    assertEquals("Open-ended straight draw", d.label());
    assertEquals("8 or K · 8 cards", d.detail());
    assertEquals("Bottom pair", HandReading.made(Cards.parse("2c Jd"), Cards.parse("2h 9c Ts Qh")));
    var doubleGut = draw("5s 7h", "3c 6d 9h");
    assertEquals("Double gutshot", doubleGut.label());
    assertEquals("4 or 8 · 8 cards", doubleGut.detail());
    assertEquals("Gutshot", draw("6c 7d", "9s Th Kd").label());
    assertEquals("8 · 4 cards", draw("6c 7d", "9s Th Kd").detail());
  }

  @Test
  void lowAndHighAceAndNoWraparound() {
    assertEquals("6 or A · 8 cards", draw("2c 4h", "3d 5s 9d").detail());
    assertEquals("9 or A · 8 cards", draw("Qd Kh", "Ts Jc 2d").detail());
    assertEquals("5 · 4 cards", draw("As 2h", "3h 4d 8s").detail());
    assertEquals("10 · 4 cards", draw("As Kh", "Qc Jc 3s").detail());
    assertEquals("", draw("As Kh", "2h 3s 9d").label());
  }

  @Test
  void combinedDrawCountsSharedCardsJustOnce() {
    var combo = draw("8s 9s", "6s 7s Kc");
    assertEquals("Open-ender + flush draw", combo.label());
    assertEquals(15, combo.cards());
    var other = draw("As Js", "Qs 7h Ts");
    assertEquals("Gutshot + flush draw", other.label());
    assertEquals("K or any spade · 12 cards", other.detail());
    assertEquals("Flush draw", draw("As 6s", "2s 8s Qd").label());
  }

  @Test
  void boardOnlyBackdoorsMadeHandsAndRiver() {
    assertEquals("", draw("2h Jd", "5c 6c 7c 8c").label());
    assertEquals("", draw("Ah Qh", "Kh 7c 2d").label());
    assertEquals("", draw("8s 9c", "6s 7d Tc").label());
    assertEquals("Flush draw", draw("8s 9s", "6s 7s Tc").label());
    assertEquals("", draw("5s 7h", "3c 6d 9h Js Ks").label());
    assertEquals("Pair on board", HandReading.made(Cards.parse("Ad Ts"), Cards.parse("Jd Jc 6h")));
    assertEquals("Set", HandReading.made(Cards.parse("Ad As"), Cards.parse("Ac 5h 8d")));
    assertEquals("Trips", HandReading.made(Cards.parse("Ad 9s"), Cards.parse("Ac Ah 8d")));
    assertEquals("Overpair", HandReading.made(Cards.parse("Ad As"), Cards.parse("7c 5h 8d")));
  }

  @Test
  void fastEquityAgreesWithIndependentCardEnumeration() {
    int[] hole = Cards.parse("As Js");
    for (String text : List.of("Qs 7h Ts", "Qs 7h Ts Qd", "Qs 7h Ts Qd 2s", "2c 2d 2s 3h 3s")) {
      int[] board = Cards.parse(text);
      assertEquals(
          EquityAudit.reference(hole, board),
          Ranges.strengths(board)[Ranges.pair(hole[0], hole[1])],
          1e-12);
    }
  }

  private Hand spot(String street, String action, String hand, String board, boolean exploit) {
    return new Hand(
        new Settings(
            "Drill", 2, "BTN", 100, 100, "Nit", street, action, hand, board, 10, exploit, false),
        91,
        .3,
        .3);
  }

  @Test
  void turnEvaluationCountsEveryHandAndRiverWithoutSeeingActualDeal() {
    var h = spot("Turn", "Facing bet", "2c Jd", "2h 9c Ts Qh", false);
    int[] hole = h.seats[h.hero].cards;
    var dist = new Ranges(h, h.hero, false);
    var independent = AllIn.measure(hole, h.board(), dist.seats[1]);
    var report = Coach.grade(h, "Call", 0);
    assertEquals(45540, report.samples());
    assertEquals(45540, report.analysis().rollouts());
    assertTrue(report.analysis().enumerated());
    assertEquals(0, report.analysis().chosenError());
    assertEquals(independent.weighted(), report.analysis().rangeEquity(), 1e-11);
    assertEquals(independent.uniform(), report.equity(), 1e-11);
    assertEquals(1, report.options().stream().mapToDouble(Coach.Option::frequency).sum(), 1e-9);
    assertTrue(report.explanation().contains("8 of the 46"));
    Arrays.fill(h.seats[1].cards, -1);
    h.runout[4] = -1;
    assertEquals(report, Coach.grade(h, "Call", 0));
  }

  @Test
  void riverInPositionCheckEqualsEquityTimesPot() {
    Hand h = spot("River", "Unopened", "9s Kc", "8d 3h 2c As 9d", true);
    var report = Coach.grade(h, "Check", 0);
    assertEquals(990, report.analysis().rollouts());
    assertEquals(
        report.analysis().rangeEquity() * h.pot() / 10, report.analysis().chosenEv(), 1e-10);
    assertTrue(report.explanation().contains("showdown"));
  }

  @Test
  void customSizeIsEvaluatedInTheSameGame() {
    for (String street : List.of("Flop", "Turn", "River")) {
      String cards =
          switch (street) {
            case "Flop" -> "Qs Js Ts";
            case "Turn" -> "Qs Js Ts 3d";
            default -> "Qs Js Ts 3d 6c";
          };
      Hand h = spot(street, "Facing bet", "As Ks", cards, false);
      var report = Coach.grade(h, "Raise", 203);
      assertTrue(report.analysis().custom());
      var exact = report.options().stream().filter(o -> o.total() == 203).findFirst().orElseThrow();
      assertEquals(exact.ev(), report.analysis().chosenEv());
      assertEquals(1, report.options().stream().mapToDouble(Coach.Option::frequency).sum(), 1e-8);
      assertEquals(report.best().ev() - exact.ev(), report.loss(), 1e-9);
      if (exact.ev() >= report.best().ev()) assertTrue(report.accepted());
      assertFalse(report.explanation().contains("future action"));
      assertTrue(
          report.options().stream()
              .allMatch(o -> o.gapError() >= 0 && Double.isFinite(o.gapError())));
    }
  }

  @Test
  void pairedStandardErrorUsesCovariance() {
    assertEquals(0, ActionValues.pairedError(42, 42, 42, 20));
    assertEquals(Math.sqrt(12. / 90), ActionValues.pairedError(8, 8, 2, 10), 1e-12);
  }

  @Test
  void closingCallExplainsTheRealPriceAndAvoidsFutureBets() {
    var config =
        new Settings(
            "Drill",
            2,
            "BTN",
            100,
            10,
            "Nit",
            "Flop",
            "Facing bet",
            "As Ks",
            "Qs Js Ts",
            10,
            false,
            false,
            null,
            80,
            60);
    Hand h = new Hand(config, 73, .3, .3);
    var result = Coach.grade(h, "Fold", 0);
    assertTrue(result.explanation().contains("30.0%"));
    assertTrue(result.explanation().contains("20 BB"));
    assertTrue(result.explanation().contains("14.00 BB"));
    assertFalse(result.explanation().contains("later"));
    assertEquals("Folded too soon", result.analysis().focus());
  }
}
