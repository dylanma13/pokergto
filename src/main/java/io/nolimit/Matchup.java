package io.nolimit;

import java.util.*;

/** Hypothetical showdown. The caller supplies both hands and the visible board only. */
record Matchup(List<String> opponent, int wins, int ties, int losses, List<Next> next) {
  record Next(String card, double equity) {}

  private static int result(int[] hero, int[] other, int[] board) {
    return Integer.compare(
        Cards.score(hero[0], hero[1], board), Cards.score(other[0], other[1], board));
  }

  static Matchup evaluate(int[] hero, int[] visible, String opponent) {
    if (opponent == null || opponent.length() > 20)
      throw new IllegalArgumentException("Enter two cards, for example Ah Kc.");
    int[] other = Cards.parse(opponent);
    if (other.length != 2) throw new IllegalArgumentException("Enter both opponent cards.");
    int[] remaining = Cards.remaining(hero, visible, other);
    if (visible.length == 0) {
      int first = Ranges.pair(hero[0], hero[1]), second = Ranges.pair(other[0], other[1]);
      int points = PreflopEquity.points(first, second);
      int ties = PreflopEquity.ties(first, second);
      int wins = (points - ties) / 2;
      return new Matchup(
          Cards.names(other), wins, ties, PreflopEquity.BOARDS - wins - ties, List.of());
    }
    if (visible.length == 5) {
      int value = result(hero, other, visible);
      return new Matchup(
          Cards.names(other), value > 0 ? 1 : 0, value == 0 ? 1 : 0, value < 0 ? 1 : 0, List.of());
    }
    int[] board = Arrays.copyOf(visible, 5);
    boolean flop = visible.length == 3;
    int wins = 0, ties = 0, losses = 0;
    // Both orders lead to the same showdown. Credit each possible next card once.
    int[] points = new int[remaining.length];
    for (int i = 0; i < remaining.length; i++) {
      board[visible.length] = remaining[i];
      for (int j = 0; j < (flop ? i : 1); j++) {
        if (flop) board[4] = remaining[j];
        int value = result(hero, other, board);
        if (value == 0) ties++;
        else if (value > 0) wins++;
        else losses++;
        points[i] += 1 + value;
        if (flop) points[j] += 1 + value;
      }
    }
    List<Next> next = new ArrayList<>();
    for (int i = 0; i < remaining.length; i++)
      next.add(new Next(Cards.name(remaining[i]), points[i] / (flop ? 88. : 2.)));
    next.sort(Comparator.comparingDouble(Next::equity).reversed());
    return new Matchup(Cards.names(other), wins, ties, losses, next);
  }
}
