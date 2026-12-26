package io.nolimit;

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
    int tolerance,
    boolean exploit,
    boolean deep,
    Map<String, SeatConfig> seats,
    int potBefore,
    int facingSize,
    boolean natural,
    boolean allLive) {
  Settings(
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
      int tolerance,
      boolean exploit,
      boolean deep,
      Map<String, SeatConfig> seats,
      int potBefore,
      int facingSize) {
    this(
        mode,
        players,
        position,
        depth,
        opponentDepth,
        profile,
        street,
        spot,
        hole,
        board,
        tolerance,
        exploit,
        deep,
        seats,
        potBefore,
        facingSize,
        false,
        false);
  }

  Settings single() {
    return new Settings(
        "Drill",
        players,
        position,
        depth,
        opponentDepth,
        profile,
        street,
        spot,
        hole,
        board,
        tolerance,
        exploit,
        deep,
        seats,
        potBefore,
        facingSize,
        natural,
        allLive);
  }

  public record SeatConfig(int depth, String profile) {}

  public Settings {
    seats = seats == null ? Map.of() : new LinkedHashMap<>(seats);
    hole = hole == null ? "" : hole.trim();
    board = board == null ? "" : board.trim();
  }

  Settings(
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
      int tolerance,
      boolean exploit,
      boolean deep) {
    this(
        mode,
        players,
        position,
        depth,
        opponentDepth,
        profile,
        street,
        spot,
        hole,
        board,
        tolerance,
        exploit,
        deep,
        Map.of(),
        0,
        0);
  }

  Settings deeper() {
    return review(exploit, true);
  }

  Settings review(boolean useProfile, boolean extended) {
    return new Settings(
        mode,
        players,
        position,
        depth,
        opponentDepth,
        profile,
        street,
        spot,
        hole,
        board,
        tolerance,
        useProfile,
        extended,
        seats,
        potBefore,
        facingSize,
        natural,
        allLive);
  }

  Settings(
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
    this(
        mode,
        players,
        position,
        depth,
        opponentDepth,
        profile,
        street,
        spot,
        hole,
        board,
        tolerance,
        false,
        false);
  }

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

  boolean pushFold() {
    return "Shove or fold".equals(spot);
  }

  void validate() {
    if (pushFold()
        && (!"Drill".equals(mode)
            || players != 2
            || !"Preflop".equals(street)
            || !"GTO".equals(profile)
            || exploit
            || !seats.isEmpty()
            || !PushFold.DEPTHS.contains(depth)
            || depth != opponentDepth))
      throw new IllegalArgumentException("Use two equal stacks in a preflop shove-or-fold drill.");
    if (mode == null
        || position == null
        || profile == null
        || street == null
        || spot == null
        || !List.of("Hand", "Drill").contains(mode)
        || players < 2
        || players > 9
        || !(position.equals("Random") || List.of(positions(players)).contains(position))
        || (!pushFold() && !DEPTHS.contains(depth))
        || !(pushFold() || opponentDepth == 0 || DEPTHS.contains(opponentDepth))
        || !(profile.equals("Mixed") || PROFILES.contains(profile))
        || !(street.equals("Random") || List.of(STREETS).contains(street))
        || !List.of("Random", "Unopened", "Facing bet", "3-bet", "4-bet", "Shove or fold")
            .contains(spot)
        || tolerance < 0
        || tolerance > 40) throw new IllegalArgumentException("Check the table configuration.");
    for (var entry : seats.entrySet()) {
      var config = entry.getValue();
      if (!List.of(positions(players)).contains(entry.getKey())
          || config == null
          || config.profile() == null
          || !(config.depth() == 0 || DEPTHS.contains(config.depth()))
          || !("Mixed".equals(config.profile()) || PROFILES.contains(config.profile())))
        throw new IllegalArgumentException("Check the individual seats.");
    }
    if (hole.length() > 20 || board.length() > 30)
      throw new IllegalArgumentException("Use short card names such as As Kh.");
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
    if (potBefore != 0 || facingSize != 0) {
      if (!mode.equals("Drill")
          || expected == 0
          || !(spot.equals("Facing bet") || spot.equals("Unopened")))
        throw new IllegalArgumentException(
            "Choose a postflop drill with an unopened pot or a bet.");
      if (potBefore < players * 10
          || potBefore > players * 5000
          || facingSize < 0
          || (spot.equals("Facing bet") ? facingSize < 10 : facingSize != 0))
        throw new IllegalArgumentException(
            "Use at least 1 BB per player in the pot and at least 1 BB for a bet.");
      // A saved configuration must work even when the smallest mixed stack is dealt.
      int lowest = depth;
      for (String pos : positions(players)) {
        if (pos.equals(position)) continue;
        int stack = seats.containsKey(pos) ? seats.get(pos).depth() : opponentDepth;
        lowest = Math.min(lowest, stack == 0 ? 10 : stack);
      }
      if ((potBefore + players - 1) / players + Math.max(1, facingSize) > lowest * 10)
        throw new IllegalArgumentException(
            "This pot and bet exceed the shortest starting stack. Mixed stacks can be as short as"
                + " 10 BB.");
    }
  }
}
