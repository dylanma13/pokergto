package io.nolimit;

import static io.nolimit.GameSearch.BINS;

import java.util.*;

/**
 * Evaluate every remaining heads-up deal in the frozen turn/river abstraction. The turn order
 * matters. Compare both orders, but rank the final hands only once.
 */
final class FlopEvaluation {
  static final int OUTCOMES = 47 * 46 * 990;
  private static final int REACH = 3 * BINS * BINS * BINS * BINS * BINS;
  private final double[] probability = new double[REACH];
  private double total, won;
  private int count;

  FlopEvaluation(FlopRunouts lookup, Ranges ranges, int opponent, int[] hole) {
    int pair = Ranges.pair(hole[0], hole[1]);
    int[] deck = Cards.remaining(hole, ranges.board);
    int[] board = Arrays.copyOf(ranges.board, 5);
    var prior = ranges.seats[opponent];
    for (int i = 1; i < deck.length; i++) {
      board[3] = deck[i];
      for (int j = 0; j < i; j++) {
        board[4] = deck[j];
        int rank = Cards.score(hole[0], hole[1], board);
        int heroRiver = lookup.river(deck[i], deck[j], pair);
        long dead = Ranges.bits(pair) | Ranges.bits(Ranges.pair(deck[i], deck[j]));
        for (int p : prior.legal) {
          if ((Ranges.bits(p) & dead) != 0) continue;
          int showdown = Integer.compare(rank, Cards.score(p / 52, p % 52, board));
          double weight = prior.weights[p];
          int rivalRiver = lookup.river(deck[i], deck[j], p);
          int flop = GameSearch.bin(ranges.strength[p]);
          int suffix = 3 * (heroRiver * BINS + rivalRiver) + showdown + 1;
          add(lookup, weight, flop, suffix, deck[i], pair, p);
          add(lookup, weight, flop, suffix, deck[j], pair, p);
          count += 2;
          total += 2 * weight;
          won += (showdown + 1) * weight;
        }
      }
    }
    if (count != OUTCOMES) throw new IllegalStateException("Incomplete flop evaluation");
  }

  private void add(
      FlopRunouts table, double weight, int flop, int suffix, int card, int hero, int rival) {
    int turn = table.turn(card, hero) * BINS + table.turn(card, rival);
    int key = (flop * BINS * BINS + turn) * (3 * BINS * BINS) + suffix;
    probability[key] += weight;
  }

  double equity() {
    return Math.clamp(won / total, 0., 1.);
  }

  interface Consumer {
    void accept(
        double weight,
        int flop,
        int leftTurn,
        int rightTurn,
        int leftRiver,
        int rightRiver,
        int winner);
  }

  void each(int lane, int lanes, Consumer consumer) {
    for (int index = lane; index < probability.length; index += lanes) {
      if (probability[index] == 0) continue;
      int key = index / 3;
      int rightRiver = key % BINS;
      key /= BINS;
      int leftRiver = key % BINS;
      key /= BINS;
      int rightTurn = key % BINS;
      key /= BINS;
      consumer.accept(
          probability[index] / total,
          key / BINS,
          key % BINS,
          rightTurn,
          leftRiver,
          rightRiver,
          index % 3 - 1);
    }
  }
}
