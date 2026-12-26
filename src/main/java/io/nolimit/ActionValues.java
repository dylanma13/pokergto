package io.nolimit;

import static java.lang.Math.*;

/**
 * Paired, importance-weighted action samples. The expected value uses weights w. Its sampling
 * variance needs w² times the residual about that first mean. Keep centered sums online so
 * deterministic payoffs have zero variance.
 */
final class ActionValues {
  final double[] mean;
  private final double[] squaredMean;
  private final double[][] products;
  private int size;
  private double mass, sumSquares;

  ActionValues(int n) {
    mean = new double[n];
    squaredMean = new double[n];
    products = new double[n][n];
  }

  void add(double[] sample, double weight) {
    double w2 = weight * weight;
    size++;
    mass += weight;
    sumSquares += w2;
    for (int i = 0; i < mean.length; i++) {
      mean[i] += (sample[i] - mean[i]) * weight / mass;
      double delta = (sample[i] - squaredMean[i]) * w2;
      squaredMean[i] += delta / sumSquares;
      for (int j = 0; j <= i; j++) products[i][j] += delta * (sample[j] - squaredMean[j]);
    }
  }

  double mass() {
    return mass;
  }

  double effectiveSize() {
    return mass * mass / sumSquares;
  }

  private double centered(int i, int j) {
    return products[max(i, j)][min(i, j)]
        + sumSquares * (squaredMean[i] - mean[i]) * (squaredMean[j] - mean[j]);
  }

  double error(int i) {
    return sqrt(max(0, centered(i, i) * size / max(1, size - 1))) / mass;
  }

  double gapError(int i, int j) {
    return pairedError(centered(i, i), centered(j, j), centered(i, j), size) * size / mass;
  }

  static double pairedError(double a, double b, double cross, int n) {
    return sqrt(max(0, (a + b - 2 * cross) / max(1, n - 1) / n));
  }
}
