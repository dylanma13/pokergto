package io.riverlab;

import java.util.*;

public record Settings(
    String mode,
    int players,
    String position,
    int depth,
    int opponentDepth,
    String profile,
    String street,
    String spot,
    String hole,
    String board,
    int tolerance) {
  static final String[] STREETS = {"Preflop", "Flop", "Turn", "River"};
  static final List<String> PROFILES =
      List.of("GTO", "Nit", "TAG", "LAG", "Calling station", "Maniac", "Recreational");
  static final List<Integer> DEPTHS = List.of(10, 20, 30, 40, 50, 75, 100, 150, 200, 250, 300, 500);

  // Seats run clockwise, starting with the button.
  static String[] positions(int players) {
    if (players == 2) return new String[] {"BTN", "BB"};
    String[][] extra = {
      {},
      {"CO"},
      {"HJ", "CO"},
      {"UTG", "HJ", "CO"},
      {"UTG", "LJ", "HJ", "CO"},
      {"UTG", "UTG+1", "LJ", "HJ", "CO"},
      {"UTG", "UTG+1", "UTG+2", "LJ", "HJ", "CO"}
    };
    var seats = new ArrayList<>(List.of("BTN", "SB", "BB"));
    seats.addAll(List.of(extra[players - 3]));
    return seats.toArray(String[]::new);
  }

  void validate() {
    if (!List.of("Hand", "Drill").contains(mode)
        || players < 2
        || players > 9
        || !(position.equals("Random") || List.of(positions(players)).contains(position))
        || !DEPTHS.contains(depth)
        || !(opponentDepth == 0 || DEPTHS.contains(opponentDepth))
        || !(profile.equals("Mixed") || PROFILES.contains(profile))
        || !(street.equals("Random") || List.of(STREETS).contains(street))
        || !List.of("Random", "Unopened", "Facing bet", "3-bet", "4-bet").contains(spot)
        || tolerance < 0
        || tolerance > 40) throw new IllegalArgumentException("Check the table configuration.");
    int[] hand = Cards.parse(hole), community = Cards.parse(board);
    if (hand.length != 0 && hand.length != 2)
      throw new IllegalArgumentException("Enter both hole cards.");
    int expected =
        switch (street) {
          case "Flop" -> 3;
          case "Turn" -> 4;
          case "River" -> 5;
          default -> 0;
        };
    if (community.length != 0 && (community.length != expected || mode.equals("Hand")))
      throw new IllegalArgumentException("Match the board to a specific drill street.");
    Cards.remaining(hand, community);
  }
}
