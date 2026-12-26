package io.nolimit;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class DealMixerTest {
  private Hand deal(DealMixer.Rotation r, int seed, Settings s) {
    Hand h = new DealMixer(r, seed).deal(s, new PlayerModel(), .3, .3);
    Set<Integer> cards = new HashSet<>();
    for (Hand.Seat seat : h.seats) for (int c : seat.cards) assertTrue(cards.add(c));
    for (int c : h.runout) assertTrue(cards.add(c));
    assertTrue(h.done || h.turn == h.hero);
    assertEquals(s, h.settings);
    return h;
  }

  @Test
  void rotateEverySeatAndStreetWithoutBoundaryRepeats() {
    var r = new DealMixer.Rotation();
    int lastStreet = -1;
    for (int n = 2; n <= 9; n++) {
      var s = new Settings("Drill", n, "Random", 100, 0, "Mixed", "Random", "Random", "", "", 10);
      int last = -1;
      Set<Integer> seats = new HashSet<>(), streets = new HashSet<>();
      for (int i = 0; i < n * 8; i++) {
        var h = deal(r, 200 * n + i, s);
        if (i % n == 0) seats.clear();
        if (i % 4 == 0) streets.clear();
        assertTrue(seats.add(h.hero));
        assertTrue(streets.add(h.round));
        assertNotEquals(last, h.hero);
        assertNotEquals(lastStreet, h.round);
        assertFalse(h.seats[h.hero].folded);
        assertTrue(h.live() >= 2);
        if (h.round > 0) assertTrue(h.live() <= 4);
        last = h.hero;
        lastStreet = h.round;
      }
    }
  }

  @Test
  void flopsAreMixedWithoutGuaranteeingAHit() {
    var r = new DealMixer.Rotation();
    var s = new Settings("Drill", 6, "Random", 100, 100, "Mixed", "Flop", "Facing bet", "", "", 10);
    int[] counts = new int[4];
    for (int i = 0; i < 100; i++) {
      Hand h = deal(r, 1000 + i, s);
      var seat = h.seats[h.hero];
      int[] c = seat.cards;
      assertTrue(h.owed(seat) > 0);
      counts[DealMixer.classify(c[0], c[1], h.board()).ordinal()]++;
    }
    assertArrayEquals(new int[] {20, 30, 30, 20}, counts);
  }

  @Test
  void customCardsAndSeatsTakePriority() {
    var r = new DealMixer.Rotation();
    var s =
        new Settings(
            "Drill",
            8,
            "CO",
            100,
            100,
            "Mixed",
            "Turn",
            "Unopened",
            "2c 7d",
            "As Kh 4c 9d",
            10,
            false,
            false,
            null,
            0,
            0,
            false,
            true);
    var h = deal(r, 271, s);
    assertEquals(8, h.live());
    assertEquals("CO", h.seats[h.hero].pos);
    assertArrayEquals(Cards.parse(s.board()), h.board());
    assertArrayEquals(Cards.parse(s.hole()), h.seats[h.hero].cards);
    assertTrue(r.targets.isEmpty());
    var natural =
        new Settings(
            "Drill", 6, "Random", 100, 100, "Mixed", "Random", "Random", "", "", 10, false, false,
            null, 0, 0, true, false);
    for (int i = 0; i < 20; i++) deal(r, 370 + i, natural);
    assertTrue(r.targets.isEmpty());
  }

  @Test
  void fullHandsCycleStartingPositions() {
    var r = new DealMixer.Rotation();
    Set<Integer> seats = new HashSet<>();
    var s =
        new Settings(
            "Hand", 6, "Random", 100, 100, "Calling station", "Random", "Random", "", "", 10);
    for (int i = 0; i < 6; i++) {
      var h = deal(r, 145 + i, s);
      assertTrue(seats.add(h.hero));
      assertEquals(0, h.round);
      assertTrue(h.board().length == 0);
    }
  }
}
