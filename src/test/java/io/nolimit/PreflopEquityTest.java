package io.nolimit;

import static io.nolimit.PreflopEquity.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class PreflopEquityTest {
  @Test
  void removalAndReversalAreConsistentForEveryClass() {
    assertEquals(1326, Arrays.stream(combos).sum());
    for (int i = 0; i < N; i++) {
      assertEquals(1225, Arrays.stream(compatible[i]).sum());
      for (int j = 0; j < N; j++) {
        assertEquals(compatible[i][j] * combos[i], compatible[j][i] * combos[j]);
        assertEquals(1, share[i][j] + share[j][i], 1e-12);
      }
    }
    assertEquals(1, compatible[labels.indexOf("AA")][labels.indexOf("AA")]);
    assertEquals(2, compatible[labels.indexOf("AA")][labels.indexOf("AKs")]);
    assertEquals(6, compatible[labels.indexOf("AA")][labels.indexOf("AKo")]);
  }

  @Test
  void verifyEquityAndSuitSensitiveRanges() {
    int[] aces = Cards.parse("As Ac");
    var uniform = new Ranges.Distribution(Cards.remaining(), p -> 1);
    var result = AllIn.measure(aces, new int[0], uniform);
    assertEquals(.85204, result.uniform(), .00002);
    assertEquals(result.weighted(), result.uniform(), 1e-12);
    assertEquals(1_225 * 1_712_304, result.count());
    var ak = Cards.parse("As Ks");
    var q1 = Cards.parse("Qs Qh");
    var q2 = Cards.parse("Qd Qh");
    int first = Ranges.pair(ak[0], ak[1]);
    int same = Ranges.pair(q1[0], q1[1]);
    int different = Ranges.pair(q2[0], q2[1]);
    assertNotEquals(points(first, same), points(first, different));
    assertEquals(2 * BOARDS, points(first, same) + points(same, first));
    var prior =
        new Ranges.Distribution(Cards.remaining(), p -> p == same ? 2 : p == different ? 1 : 0);
    assertEquals(
        (points(first, same) * 2. + points(first, different)) / (6. * BOARDS),
        AllIn.measure(ak, new int[0], prior).weighted(),
        1e-12);
  }

  @Test
  void allInUsesTheCorrectPotWithoutFutureInformation() {
    var h = SolverAudit.shove(100);
    var result = AllIn.solve(h);
    var e = result.estimate();
    assertEquals(DEALS, e.samples());
    assertEquals(e.equity() * 200 - 99, e.lines().getLast().ev(), 1e-10);
    h.seats[h.hero].cards = Cards.parse("6s 6d");
    h.runout = Cards.parse("As Ks Qs Js Ts");
    assertEquals(result, AllIn.solve(h));
  }
}
