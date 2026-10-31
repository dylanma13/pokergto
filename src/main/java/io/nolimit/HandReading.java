package io.nolimit;

import java.util.*;

/** Poker descriptions derived solely from hero's cards and the current board. */
final class HandReading {
  private static final String[] SUITS = {"club", "diamond", "heart", "spade"};
  private static final String[] RANKS = {
    "2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K", "A"
  };
  private static final Draw NONE = new Draw(0, -1, false);

  record Draw(int completions, int suit, boolean openEnded) {
    boolean flush() {
      return suit >= 0;
    }

    int ranks() {
      return Integer.bitCount(completions);
    }

    // Distinct cards that make a draw on the next street. Some may also help a rival.
    int cards() {
      return (flush() ? 9 : 0) + (flush() ? 3 : 4) * ranks();
    }

    String label() {
      String straight =
          openEnded
              ? "Open-ended straight draw"
              : ranks() > 1 ? "Double gutshot" : ranks() == 1 ? "Gutshot" : "";
      if (!flush()) return straight;
      return straight.isEmpty()
          ? "Flush draw"
          : (openEnded ? "Open-ender" : straight) + " + flush draw";
    }

    String detail() {
      if (cards() == 0) return "";
      List<String> ways = new ArrayList<>();
      for (int i = 0; i < 13; i++) if ((completions & (1 << i)) != 0) ways.add(RANKS[i]);
      if (flush()) ways.add("any " + SUITS[suit]);
      return String.join(" or ", ways) + " · " + cards() + " cards";
    }
  }

  static Draw draws(int a, int b, int[] board) {
    if (board.length < 3 || board.length >= 5) return NONE;
    int made = Cards.score(a, b, board) >>> 20;
    if (made >= 5) return NONE;
    int ranks = 0, held = 1 << (a / 4) | 1 << (b / 4);
    int countA = 1 + (a % 4 == b % 4 ? 1 : 0), countB = countA;
    for (int c : board) {
      ranks |= 1 << (c / 4);
      if (c % 4 == a % 4) countA++;
      if (c % 4 == b % 4) countB++;
    }
    int flush = countA == 4 ? a % 4 : countB == 4 ? b % 4 : -1;
    if (made == 4) return flush < 0 ? NONE : new Draw(0, flush, false);
    int combined = ranks | held, outs = 0;
    boolean open = false;
    int previous = 0;
    for (int i = -1; i < 9; i++) {
      // Wheel first, then 23456 through TJQKA. No wrapping from king to deuce.
      int window = i < 0 ? 0x100f : 31 << i;
      int missing = window & ~combined;
      if (Integer.bitCount(missing) == 1 && (window & held & ~ranks) != 0) {
        outs |= missing;
        // Two distinct ends of the same four consecutive ranks, including 2345.
        if (previous != 0 && previous != missing) open = true;
        previous = missing;
      } else previous = 0;
    }
    return outs == 0 && flush < 0 ? NONE : new Draw(outs, flush, open);
  }

  static String made(int[] hole, int[] board) {
    if (board.length == 0) return Cards.group(hole);
    int a = hole[0] / 4, b = hole[1] / 4;
    int score = Cards.score(hole[0], hole[1], board), cat = score >>> 20;
    int boardRanks = 0;
    for (int card : board) boardRanks |= 1 << (card / 4);
    if (cat == 8 && (score & 15) == 12) return "Royal flush";
    if (cat == 3) {
      int trips = (score >> 8) & 15;
      if (a == b && a == trips) return "Set";
      if (a == trips || b == trips) return "Trips";
      return "Trips on board";
    }
    if (cat != 1) return Cards.CLASSES[cat];
    int pair = (score >> 12) & 15;
    if (pair != a && pair != b) return "Pair on board";
    int higher = Integer.bitCount(boardRanks >>> (pair + 1));
    if (a == b) {
      if (higher == 0) return "Overpair";
      return higher == board.length ? "Underpair" : "Pocket pair";
    }
    return higher == 0
        ? "Top pair"
        : higher == board.length - 1
            ? "Bottom pair"
            : higher == 1 ? "Second pair" : higher == 2 ? "Third pair" : "Fourth pair";
  }
}
