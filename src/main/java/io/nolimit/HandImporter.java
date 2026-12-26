package io.nolimit;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.regex.*;

/**
 * English PokerStars cash histories. Only public play and the dealt player's cards enter a
 * snapshot.
 */
final class HandImporter {
  private static final String MONEY = "[$€£]?([0-9]{1,9}(?:\\.[0-9]{1,6})?)";
  private static final Pattern HEADER =
      Pattern.compile(
          "PokerStars (?:Zoom )?Hand #(\\d{1,24}):\\s+Hold'em No Limit\\s+\\("
              + MONEY
              + "/"
              + MONEY
              + "(?: [A-Z]{3})?\\).*");
  private static final Pattern TABLE = Pattern.compile("Table .*Seat #(\\d{1,2}) is the button");
  private static final Pattern SEAT =
      Pattern.compile("Seat (\\d{1,2}): (.{1,100}) \\(" + MONEY + " in chips\\)(.*)");
  private static final Pattern POST =
      Pattern.compile("(.{1,100}): posts (small|big) blind " + MONEY);
  private static final Pattern DEALT = Pattern.compile("Dealt to (.{1,100}) \\[([^\\]]+)]");
  private static final Pattern ACTION =
      Pattern.compile(
          "(.{1,100}): (folds|checks|calls|bets|raises)(?: "
              + MONEY
              + ")?(?: to "
              + MONEY
              + ")?( and is all-in)?");
  private static final Pattern BOARD =
      Pattern.compile("\\*\\*\\* (FLOP|TURN|RIVER) \\*\\*\\* \\[([^\\]]+)](?: \\[([^\\]]+)])?");
  private static final Pattern SUMMARY = Pattern.compile("\\*\\*\\* SUMMARY \\*\\*\\*");

  record Spot(String token, String action, int total) {}

  record Parsed(String id, List<Spot> decisions, boolean showdown) {}

  record Player(int number, String name, int chips) {}

  private final ReplayCodec codec;
  private final Hand h = new Hand();
  private final List<Spot> decisions = new ArrayList<>();
  private final Map<Integer, Player> seats = new TreeMap<>();
  private final SplittableRandom random;
  private BigDecimal bb;
  private String small, big, hero;
  private int sb, button, shown;
  private int[] hole, visible = {};
  private List<Player> players;
  private int line;

  HandImporter(ReplayCodec codec, long seed) {
    this.codec = codec;
    random = new SplittableRandom(seed);
  }

  private void require(boolean ok, String reason) {
    if (!ok) throw new IllegalArgumentException("Line " + line + " · " + reason);
  }

  private int chips(String money) {
    require(money != null, "Missing chip amount.");
    BigDecimal amount = new BigDecimal(money).movePointRight(1).divide(bb, 0, RoundingMode.HALF_UP);
    require(
        amount.signum() > 0 && amount.compareTo(BigDecimal.valueOf(100000)) <= 0,
        "Chip amount must round to 0.1–10,000 BB.");
    return amount.intValueExact();
  }

  Parsed parse(String source) {
    require(source != null && source.length() <= 65536, "Use one text hand up to 64 KB.");
    List<String> text = source.replace("\uFEFF", "").strip().lines().map(String::strip).toList();
    line = 1;
    require(!text.isEmpty() && text.size() <= 512, "Empty or oversized hand.");
    Matcher header = HEADER.matcher(text.getFirst());
    require(header.matches(), "Expected an English PokerStars no-limit Hold’em cash hand.");
    h.id = "ps:" + header.group(1);
    bb = new BigDecimal(header.group(3));
    require(bb.signum() > 0, "Invalid big blind.");
    sb = chips(header.group(2));
    require(sb < 10, "Expected a smaller first blind.");
    boolean holeSection = false, summary = false, ended = false;
    for (int i = 1; i < text.size(); i++) {
      line = i + 1;
      String s = text.get(i);
      require(s.length() <= 1024, "Line too long.");
      if (s.isEmpty()) continue;
      if (SUMMARY.matcher(s).matches()) {
        summary = true;
        break;
      }
      require(!s.startsWith("PokerStars "), "Unexpected new hand.");
      if (!holeSection) {
        if (s.equals("*** HOLE CARDS ***")) holeSection = true;
        else setup(s);
        continue;
      }
      if (s.startsWith("*** SHOW DOWN ***") || s.startsWith("*** SHOWDOWN ***")) {
        require(h.done, "Premature showdown.");
        ended = true;
        continue;
      }
      if (ended) continue;
      if (s.startsWith("Dealt to ")) {
        Matcher m = DEALT.matcher(s);
        require(m.matches() && hero == null, "Expected one player with known cards.");
        hero = m.group(1);
        hole = Cards.parse(m.group(2));
        require(hole.length == 2, "Expected two hole cards.");
        begin();
        continue;
      }
      require(hero != null, "Missing Dealt to line.");
      if (s.startsWith("***")) {
        board(s);
        continue;
      }
      if (s.startsWith("Uncalled bet ")
          || s.contains(" collected ")
          || s.contains(": shows ")
          || s.contains(": doesn't show hand")
          || s.contains(": mucks hand")) {
        require(h.done, "Incomplete betting round.");
        continue;
      }
      if (s.matches(
              ".{1,100} (?:has timed out|has returned|is disconnected|is connected|leaves the"
                  + " table|sits out|joins the table.*)")
          || s.contains(" said, \"")) continue;
      action(s);
    }
    require(summary && h.done, "Incomplete hand. Include all actions and the summary.");
    require(!decisions.isEmpty(), "No decisions by the dealt player.");
    return new Parsed(h.id, decisions, h.showdown && !h.seats[h.hero].folded);
  }

  private void setup(String s) {
    Matcher table = TABLE.matcher(s), seat = SEAT.matcher(s), post = POST.matcher(s);
    if (table.matches()) button = Integer.parseInt(table.group(1));
    else if (seat.matches()) {
      if (seat.group(4).contains("sitting out")) return;
      require(seat.group(4).isBlank(), "Unsupported seat or stack format.");
      int n = Integer.parseInt(seat.group(1));
      require(
          n >= 1
              && n <= 9
              && seats.putIfAbsent(n, new Player(n, seat.group(2), chips(seat.group(3)))) == null,
          "Invalid seat.");
    } else if (post.matches()) {
      if (post.group(2).equals("small")) {
        require(small == null && chips(post.group(3)) == sb, "Unexpected small blind.");
        small = post.group(1);
      } else {
        require(big == null && chips(post.group(3)) == 10, "Unexpected big blind.");
        big = post.group(1);
      }
    } else if (s.contains(": posts ") || s.contains("straddle") || s.startsWith("Seat "))
      require(false, "Only standard blinds and active cash-game seats are supported.");
  }

  private void begin() {
    int n = seats.size();
    require(
        n >= 2 && n <= 9 && seats.containsKey(button),
        "Expected 2–9 active seats and a live button.");
    players = new ArrayList<>(seats.values());
    Collections.rotate(players, -players.indexOf(seats.get(button)));
    int blind = n == 2 ? 0 : 1;
    require(
        players.get(blind).name.equals(small) && players.get(blind + 1).name.equals(big),
        "Blinds do not match the active seats.");
    h.hero = -1;
    h.seats = new Hand.Seat[n];
    String[] positions = Settings.positions(n);
    Set<String> names = new HashSet<>();
    for (int i = 0; i < n; i++) {
      Player p = players.get(i);
      require(names.add(p.name), "Duplicate player.");
      if (p.name.equals(hero)) h.hero = i;
      var seat = h.seats[i] = new Hand.Seat();
      seat.pos = positions[i];
      seat.profile = i == h.hero ? "You" : "GTO";
      seat.initial = seat.stack = p.chips;
    }
    require(h.hero >= 0, "Dealt player is missing from the table.");
    var user = h.seats[h.hero];
    // Setup controls offer fixed depths. Actual play uses the precise imported seat stacks.
    int depth =
        Settings.DEPTHS.stream()
            .min(Comparator.comparingInt(x -> Math.abs(10 * x - user.initial)))
            .orElseThrow();
    h.settings =
        new Settings("Hand", n, user.pos, depth, depth, "GTO", "Random", "Random", "", "", 10);
    h.seed = random.nextLong();
    h.aggression = h.foldRate = .30;
    h.price = 10;
    h.seats[blind].put(sb);
    h.seats[blind + 1].put(10);
    h.turn = (blind + 2) % n;
    h.log.add("PokerStars #" + h.id.substring(3) + " · Blinds " + Hand.bb(sb) + " / 1 BB");
    redeal();
    h.advance(false);
  }

  private void redeal() {
    int[] deck = Cards.remaining(hole, visible);
    Cards.shuffle(deck, deck.length, random);
    int k = 0;
    for (int i = 0; i < h.seats.length; i++)
      h.seats[i].cards = i == h.hero ? hole : new int[] {deck[k++], deck[k++]};
    h.runout = Arrays.copyOf(visible, 5);
    for (int i = visible.length; i < 5; i++) h.runout[i] = deck[k++];
  }

  private void board(String s) {
    Matcher m = BOARD.matcher(s);
    require(m.matches(), "Expected a single board dealt once.");
    int street = List.of("", "FLOP", "TURN", "RIVER").indexOf(m.group(1));
    require(
        street == shown + 1 && (h.round == street || h.done && h.showdown), "Street out of order.");
    int[] cards = Cards.parse(m.group(2) + (m.group(3) == null ? "" : " " + m.group(3)));
    require(
        cards.length == street + 2 && Arrays.equals(visible, Arrays.copyOf(cards, visible.length)),
        "Community cards changed.");
    visible = cards;
    shown = street;
    redeal();
    if (!h.done)
      h.log.set(
          h.log.size() - 1,
          Settings.STREETS[street] + " · " + String.join(" ", Cards.names(visible)));
  }

  private void action(String s) {
    Matcher m = ACTION.matcher(s);
    require(m.matches(), "Unsupported action or hand format.");
    require(
        !h.done && h.round == shown && h.step < 120 && players.get(h.turn).name.equals(m.group(1)),
        "Action out of order or missing board.");
    String action =
        switch (m.group(2)) {
          case "folds" -> "Fold";
          case "checks" -> "Check";
          case "bets" -> "Bet";
          case "raises" -> "Raise";
          default -> "Call";
        };
    var seat = h.seats[h.turn];
    int total = 0;
    require(
        (m.group(4) != null) == action.equals("Raise"),
        "Expected a raise-to amount only for a raise.");
    if (action.equals("Raise")) {
      total = chips(m.group(4));
      require(Math.abs(chips(m.group(3)) - (total - h.price)) <= 1, "Inconsistent raise amount.");
    } else if (action.equals("Bet")) total = chips(m.group(3));
    else if (action.equals("Call"))
      require(Math.abs(chips(m.group(3)) - h.owed(seat)) <= 1, "Call amount does not match.");
    else require(m.group(3) == null, "Unexpected amount.");
    if (h.turn == h.hero) {
      require(decisions.size() < 16, "Too many decisions for one hand.");
      decisions.add(new Spot(codec.seal(h), action, total));
    }
    h.act(action, total);
    if (m.group(5) != null) require(seat.stack == 0, "All-in does not match the stack.");
    h.advance(false);
  }
}
