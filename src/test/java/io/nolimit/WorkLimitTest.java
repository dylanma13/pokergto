package io.nolimit;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;

class WorkLimitTest {
  @Test
  void throttlePerAddressAndResetAtMinuteBoundary() {
    WorkLimit gate = new WorkLimit(1);
    for (int i = 0; i < 120; i++) assertTrue(gate.allowSearch("local", 71));
    assertFalse(gate.allowSearch("local", 71));
    assertTrue(gate.allowSearch("other", 71));
    assertTrue(gate.allowSearch("local", 72));
  }

  @Test
  void reserveAndReleaseSearchSlotEvenOnFailure() throws Exception {
    WorkLimit gate = new WorkLimit(1);
    var request = new MockHttpServletRequest();
    request.setServletPath("/api/act");
    var refused = new MockHttpServletResponse();
    assertThrows(
        IllegalStateException.class,
        () ->
            gate.doFilterInternal(
                request,
                new MockHttpServletResponse(),
                (req, res) -> {
                  gate.doFilterInternal(request, refused, new MockFilterChain());
                  throw new IllegalStateException("test");
                }));
    assertEquals(429, refused.getStatus());
    var ok = new MockHttpServletResponse();
    gate.doFilterInternal(request, ok, new MockFilterChain());
    assertEquals(200, ok.getStatus());
  }
}
