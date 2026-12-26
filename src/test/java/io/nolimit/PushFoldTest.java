package io.nolimit;

import static io.nolimit.PreflopEquity.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class PushFoldTest {
  private Settings game(int depth, String position) {
    return new Settings(
        "Drill", 2, position, depth, depth, "GTO", "Preflop", "Shove or fold", "As Ac", "", 10);
  }

  @Test
  void validateBothSeatsAndRejectUnrestrictedBets() {
    var button = new Hand(game(8, "BTN"), 5, .3, .3);
    var blind = new Hand(game(8, "BB"), 5, .3, .3);
    assertEquals(15, button.pot());
    assertEquals(90, blind.pot());
    assertThrows(IllegalArgumentException.class, () -> Coach.grade(button, "Call", 0));
    assertThrows(IllegalArgumentException.class, () -> Coach.grade(button, "Raise", 50));
    assertThrows(IllegalArgumentException.class, () -> Coach.grade(blind, "Raise", 80));
    assertThrows(IllegalArgumentException.class, () -> game(50, "BB").validate());
    var shove = Coach.grade(button, "Raise", 80);
    var call = Coach.grade(blind, "Call", 0);
    assertEquals(2, shove.options().size());
    assertEquals(2, call.options().size());
    assertTrue(shove.accepted() && call.accepted());
    assertTrue(shove.best().frequency() > .99 && call.best().frequency() > .99);
    assertFalse(Coach.grade(button, "Fold", 0).accepted());
    assertEquals(shove.analysis().nashConv(), call.analysis().nashConv());
    assertEquals(7. / 16, call.odds());
  }

  @Test
  void independentlyRecomputeGapAndPayoffsForBothSeats() {
    for (int depth : PushFold.DEPTHS) {
      var button = TableStudies.compute(game(depth, "BTN"));
      var blind = TableStudies.compute(game(depth, "BB"));
      double deviation = 0;
      for (int i = 0; i < N; i++) {
        var opener = button.cells().get(labels.get(i));
        var defender = blind.cells().get(labels.get(i));
        double jamValue = 0, callValue = 0, faced = 0;
        for (int j = 0; j < N; j++) {
          double chance = compatible[i][j] / 1225.;
          double jam = button.cells().get(labels.get(j)).raise();
          double call = blind.cells().get(labels.get(j)).passive();
          double returnAtShowdown = 2 * depth * share[i][j] - depth;
          jamValue += chance * ((1 - call) * 1.5 + call * (returnAtShowdown + .5));
          callValue += chance * jam * (returnAtShowdown + 1);
          faced += chance * jam;
        }
        assertEquals(jamValue, opener.options().getLast().ev(), 1e-10);
        assertEquals(callValue / faced, defender.options().getLast().ev(), 1e-10);
        deviation +=
            combos[i]
                / 1326.
                * (Math.max(0, jamValue)
                    - opener.raise() * jamValue
                    + Math.max(0, callValue)
                    - defender.passive() * callValue);
      }
      assertEquals(deviation, button.gap(), 1e-10);
      assertTrue(deviation >= 0 && deviation < .00002, "Gap at " + depth + " BB: " + deviation);
    }
  }
}
