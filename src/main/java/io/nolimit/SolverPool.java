package io.nolimit;

import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RecursiveAction;
import java.util.function.IntConsumer;

/** One process-wide pool. Logical partitions and merge order never depend on CPU count. */
final class SolverPool {
  private SolverPool() {}

  static final int THREADS = threads();
  private static final ForkJoinPool POOL = new ForkJoinPool(THREADS);

  private static int threads() {
    int defaults = Math.min(4, Runtime.getRuntime().availableProcessors());
    String override = System.getProperty("nolimit.threads", System.getenv("NOLIMIT_THREADS"));
    if (override == null || override.isBlank()) return defaults;
    try {
      return Math.clamp(Integer.parseInt(override), 1, 8);
    } catch (NumberFormatException e) {
      throw new IllegalArgumentException("NOLIMIT_THREADS must be an integer from 1 to 8.", e);
    }
  }

  static void each(int size, IntConsumer task) {
    if (size == 0) return;
    POOL.invoke(new Batch(0, size, task));
  }

  private static class Batch extends RecursiveAction {
    final int from, to;
    final IntConsumer task;

    Batch(int from, int to, IntConsumer task) {
      this.from = from;
      this.to = to;
      this.task = task;
    }

    protected void compute() {
      if (to - from == 1 || THREADS == 1) {
        for (int i = from; i < to; i++) task.accept(i);
      } else {
        int mid = (from + to) >>> 1;
        invokeAll(new Batch(from, mid, task), new Batch(mid, to, task));
      }
    }
  }
}
