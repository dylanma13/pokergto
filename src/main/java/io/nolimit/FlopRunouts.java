package io.nolimit;

import java.util.Arrays;

/**
 * Shared, immutable after construction. A turn strength averages only over unknown rivers. Two
 * cards complete the same board in either order, so river bins can share a row.
 */
final class FlopRunouts {
  private final byte[][] turns = new byte[52][];
  private final byte[][] rivers = new byte[Ranges.PAIRS][];

  FlopRunouts(int[] flop) {
    if (flop.length != 3) throw new IllegalArgumentException("Expected a flop");
    var deck = Cards.remaining(flop);
    SolverPool.each(
        deck.length,
        i -> {
          int turn = deck[i];
          int[] board = Arrays.copyOf(flop, 5);
          board[3] = turn;
          turns[turn] = bins(Arrays.copyOf(board, 4));
          for (int j = 0; j < i; j++) {
            board[4] = deck[j];
            rivers[Ranges.pair(turn, deck[j])] = bins(board);
          }
        });
  }

  private static byte[] bins(int[] board) {
    var table = BoardEquity.compute(board);
    var bins = new byte[table.length];
    for (int i = 0; i < table.length; i++) bins[i] = (byte) GameSearch.bin(table[i]);
    return bins;
  }

  int turn(int card, int hand) {
    return turns[card][hand];
  }

  int river(int first, int second, int hand) {
    return rivers[Ranges.pair(first, second)][hand];
  }
}
