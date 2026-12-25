package io.riverlab;

import java.util.*;
import java.util.random.RandomGenerator;

/** Cards are rank * 4 + suit. All comparisons include the five best cards only. */
final class Cards {
  static final String RANKS = "23456789TJQKA", SUITS = "cdhs";
  static final String[] CLASSES = {
    "High card",
    "One pair",
    "Two pair",
    "Three of a kind",
    "Straight",
    "Flush",
    "Full house",
    "Four of a kind",
    "Straight flush"
  };

  static String name(int card) {
    return "" + RANKS.charAt(card / 4) + SUITS.charAt(card % 4);
  }

  static List<String> names(int[] cards) {
    return Arrays.stream(cards).mapToObj(Cards::name).toList();
  }

  static int[] parse(String raw) {
    String clean = raw == null ? "" : raw.replaceAll("[ ,]+", "").replace("10", "T");
    if (!clean.matches("(?i)([2-9TJQKA][cdhs])*") || clean.length() > 14)
      throw new IllegalArgumentException("Use cards like As Kh or 7d 6d 2s.");
    int[] result = new int[clean.length() / 2];
    for (int i = 0; i < result.length; i++)
      result[i] =
          4 * RANKS.indexOf(Character.toUpperCase(clean.charAt(2 * i)))
              + SUITS.indexOf(Character.toLowerCase(clean.charAt(2 * i + 1)));
    return result;
  }

  static String group(int[] hole) {
    int a = hole[0] / 4, b = hole[1] / 4;
    return ""
        + RANKS.charAt(Math.max(a, b))
        + RANKS.charAt(Math.min(a, b))
        + (a == b ? "" : hole[0] % 4 == hole[1] % 4 ? "s" : "o");
  }

  static int[] remaining(int[]... known) {
    boolean[] seen = new boolean[52];
    int size = 52;
    for (int[] hand : known)
      for (int card : hand) {
        if (seen[card]) throw new IllegalArgumentException("A card can only appear once.");
        seen[card] = true;
        size--;
      }
    int[] deck = new int[size];
    int n = 0;
    for (int i = 0; i < 52; i++) if (!seen[i]) deck[n++] = i;
    return deck;
  }

  static void shuffle(int[] deck, int count, RandomGenerator rng) {
    for (int i = 0; i < count; i++) {
      int j = rng.nextInt(i, deck.length);
      int t = deck[i];
      deck[i] = deck[j];
      deck[j] = t;
    }
  }

  private static int high(int bits) {
    return 31 - Integer.numberOfLeadingZeros(bits);
  }

  private static int straight(int ranks) {
    int run = ranks & (ranks << 1) & (ranks << 2) & (ranks << 3) & (ranks << 4);
    if (run != 0) return high(run);
    return (ranks & 0x100f) == 0x100f ? 3 : -1;
  }

  private static int top(int bits, int count) {
    int value = 0;
    for (int i = 0; i < count; i++) {
      int r = high(bits);
      value = (value << 4) | r;
      bits ^= 1 << r;
    }
    return value;
  }

  // Each suit occupies a separate 13-bit lane. Category in bits 20+, kickers below.
  static int score(int a, int b, int[] board) {
    long suits = 0;
    int one = 0, two = 0, three = 0, four = 0;
    for (int i = -2; i < board.length; i++) {
      int c = i == -2 ? a : i == -1 ? b : board[i], bit = 1 << (c / 4);
      suits |= (long) bit << (13 * (c % 4));
      four |= three & bit;
      three |= two & bit;
      two |= one & bit;
      one |= bit;
    }
    int flush = 0;
    for (int i = 0; i < 4; i++, suits >>>= 13) {
      int lane = (int) suits & 8191;
      if (Integer.bitCount(lane) >= 5) flush = lane;
    }
    if (flush != 0 && straight(flush) >= 0) return (8 << 20) + straight(flush);
    if (four != 0) return (7 << 20) + (high(four) << 4) + high(one ^ four);
    if (three != 0) {
      int r = high(three), pair = two ^ (1 << r);
      if (pair != 0) return (6 << 20) + (r << 4) + high(pair);
    }
    if (flush != 0) return (5 << 20) + top(flush, 5);
    if (straight(one) >= 0) return (4 << 20) + straight(one);
    if (three != 0) return (3 << 20) + (high(three) << 8) + top(one ^ three, 2);
    if (Integer.bitCount(two) >= 2) {
      int pairs = top(two, 2);
      return (2 << 20) + (pairs << 4) + high(one ^ (1 << (pairs >> 4)) ^ (1 << (pairs & 15)));
    }
    if (two != 0) return (1 << 20) + (high(two) << 12) + top(one ^ two, 3);
    return top(one, 5);
  }

  /** Expected share against uniform unknown hands. Never takes the actual opponent cards. */
  static double equity(int[] hole, int[] publicCards, int villains, int samples) {
    int[] deck = remaining(hole, publicCards);
    int[] board = Arrays.copyOf(publicCards, 5);
    if (publicCards.length == 5 && villains == 1) {
      int hero = score(hole[0], hole[1], board);
      double sum = 0;
      for (int i = 0; i < deck.length; i++)
        for (int j = 0; j < i; j++)
          sum += 0.5 + 0.5 * Integer.compare(hero, score(deck[i], deck[j], board));
      return 2 * sum / (deck.length * (deck.length - 1));
    }
    var rng = new SplittableRandom(31L * Arrays.hashCode(hole) + Arrays.hashCode(publicCards));
    int missing = 5 - publicCards.length;
    double share = 0;
    trial:
    for (int t = 0; t < samples; t++) {
      shuffle(deck, missing + 2 * villains, rng);
      System.arraycopy(deck, 0, board, publicCards.length, missing);
      int hero = score(hole[0], hole[1], board), tied = 1;
      for (int i = missing; i < missing + 2 * villains; i += 2) {
        int villain = score(deck[i], deck[i + 1], board);
        if (villain > hero) continue trial;
        if (villain == hero) tied++;
      }
      share += 1.0 / tied;
    }
    return share / samples;
  }
}
