package io.nolimit;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class ClosingCallTest {
  private Hand spot(String street, String hole, String board, int pot, int bet) {
    return new Hand(
        new Settings(
            "Drill",
            2,
            "BTN",
            100,
            10,
            "Mixed",
            street,
            "Facing bet",
            hole,
            board,
            10,
            false,
            false,
            Map.of("BB", new Settings.SeatConfig(10, "TAG")),
            pot,
            bet),
        987,
        .35,
        .24);
  }

  @Test
  void noFutureBettingOnFlopCountsEveryCombination() {
    var hand = spot("Flop", "As Ks", "Qs Js Ts", 80, 60);
    assertEquals(140, hand.pot());
    assertEquals(60, hand.owed(hand.seats[0]));
    assertEquals("TAG", hand.seats[1].profile);
    assertEquals(0, hand.seats[1].stack);
    assertTrue(AllIn.applies(hand));
    var report = Coach.grade(hand, "Call", 0);
    assertEquals(1070190, report.samples());
    assertEquals(1, report.equity());
    assertEquals(1, report.analysis().rangeEquity());
    assertEquals(14, report.best().ev(), 1e-9);
    assertEquals("All-in enumeration", report.analysis().engine());
  }

  @Test
  void riverTieSplitsDeadMoney() {
    var hand = spot("River", "9s 8d", "As Ks Qs Js Ts", 80, 60);
    var r = Coach.grade(hand, "Fold", 0);
    assertEquals(990, r.samples());
    assertEquals(.5, r.analysis().rangeEquity(), 1e-9);
    assertEquals(4, r.loss(), 1e-9);
    assertEquals(4, r.best().ev(), 1e-9);
    assertFalse(r.accepted());
  }

  @Test
  void turnEnumerationAgreesWithIndependentDeckLoop() {
    var hand = spot("Turn", "7h 8s", "As 4h 5c Qh", 80, 60);
    var r = Coach.grade(hand, "Call", 0);
    assertEquals(45540, r.samples());
    var hero = hand.seats[0].cards;
    var deck = Cards.remaining(hero, hand.board());
    var board = Arrays.copyOf(hand.board(), 5);
    double wins = 0;
    for (int a : deck)
      for (int b : deck)
        if (a > b)
          for (int river : deck)
            if (river != a && river != b) {
              board[4] = river;
              wins +=
                  .5
                      + .5
                          * Integer.compare(
                              Cards.score(hero[0], hero[1], board), Cards.score(a, b, board));
            }
    assertEquals(wins / 45540, r.equity(), 1e-10);
    assertEquals(r.analysis().rangeEquity() * 20 - 6, r.analysis().chosenEv(), 1e-9);
  }

  @Test
  void rejectImpossibleContributionsAndUseOrdinarySearchForOpenAction() {
    assertThrows(IllegalArgumentException.class, () -> spot("Turn", "", "", 80, 61));
    assertThrows(IllegalArgumentException.class, () -> spot("Preflop", "", "", 80, 60));
    assertThrows(IllegalArgumentException.class, () -> spot("Turn", "", "", 15, 10));
    var h = spot("Flop", "", "", 79, 59);
    assertFalse(AllIn.applies(h));
    assertEquals(138, h.pot());
    assertTrue(h.canRaise(h.seats[h.hero]));
  }
}
