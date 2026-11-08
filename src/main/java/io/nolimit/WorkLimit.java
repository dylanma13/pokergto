package io.nolimit;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.Semaphore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Single-instance guard. Place edge limits and a trusted proxy in front of a public deployment. */
@Component
@Profile("production")
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
final class WorkLimit extends OncePerRequestFilter {
  private final Semaphore slots;
  private final Map<String, Integer> attempts = new HashMap<>();
  private long currentMinute;

  WorkLimit(@Value("${nolimit.search-slots:2}") int count) {
    slots = new Semaphore(Math.max(1, count));
  }

  synchronized boolean allowSearch(String address, long minute) {
    if (currentMinute != minute) {
      attempts.clear();
      currentMinute = minute;
    }
    if (attempts.size() >= 8192 && !attempts.containsKey(address)) return false;
    return attempts.merge(address, 1, Integer::sum) <= 120;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String path = request.getServletPath();
    boolean search =
        path.equals("/api/act")
            || path.equals("/api/import")
            || path.equals("/api/deal")
            || path.equals("/api/chart")
            || path.equals("/api/analyze")
            || path.equals("/api/compare")
            || path.equals("/api/matchup")
            || path.startsWith("/api/range/");
    if (search && !allowSearch(request.getRemoteAddr(), System.currentTimeMillis() / 60000)) {
      throttle(response, 60, "Too many searches. Try again in a minute.");
      return;
    }
    if (search && !slots.tryAcquire()) {
      throttle(response, 2, "All analysis slots are in use. Try again in a moment.");
      return;
    }
    try {
      chain.doFilter(request, response);
    } finally {
      if (search) slots.release();
    }
  }

  private void throttle(HttpServletResponse response, int seconds, String message)
      throws IOException {
    response.setStatus(429);
    response.setHeader("Retry-After", Integer.toString(seconds));
    response.setContentType("application/json");
    response.getWriter().write("{\"message\":\"" + message + "\"}");
  }
}
