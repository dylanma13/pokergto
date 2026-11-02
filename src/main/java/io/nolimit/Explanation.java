package io.nolimit;

import static io.nolimit.Hand.bb;
import static java.lang.Math.*;

import io.nolimit.Coach.Analysis;
import io.nolimit.Coach.Option;
import java.util.*;

/** Convert a graded move into poker language without running another calculation. */
final class Explanation {
  private Explanation() {}

  static String texture(Hand h) {
    int[] board = h.board();
    if (board.length == 0) {
      int[] cards = h.seats[h.hero].cards;
      String group = Cards.group(cards);
      String type =
          cards[0] / 4 == cards[1] / 4
              ? "pocket pair"
              : cards[0] % 4 == cards[1] % 4 ? "suited" : "offsuit";
      return group
          + " · "
          + type
          + " · "
          + (h.live() - 1)
          + " live opponent"
          + (h.live() > 2 ? "s" : "");
    }
    int ranks = 0, suits = 0;
    int[] count = new int[4];
    for (int c : board) {
      ranks |= 1 << (c / 4);
      suits |= 1 << (c % 4);
      count[c % 4]++;
    }
    int high = Arrays.stream(count).max().orElseThrow();
    String pairing = Integer.bitCount(ranks) < board.length ? "Paired" : "Unpaired";
    String suit =
        high >= 4
            ? high + " of one suit"
            : high == 3 ? "Three of one suit" : high == 1 ? "Rainbow" : "Two of one suit";
    int connected = Integer.bitCount(ranks & 0x100f);
    for (int i = 0; i < 9; i++) connected = max(connected, Integer.bitCount((ranks >> i) & 31));
    return pairing + " · " + suit + (connected >= 3 ? " · Connected" : " · Disconnected");
  }

  private static String percent(double x) {
    return String.format(Locale.ROOT, "%.1f%%", x * 100);
  }

  private static String chips(double x) {
    return String.format(Locale.ROOT, "%.2f BB", abs(x));
  }

  private static String signed(double value) {
    if (abs(value) < .005) return "0.00 BB";
    return (value < 0 ? "−" : "+") + chips(value);
  }

  private static String name(Option o) {
    return switch (o.action()) {
      case "Raise" -> "raising to " + bb(o.total()) + " BB";
      case "Bet" -> "betting " + bb(o.total()) + " BB";
      case "Check" -> "checking";
      case "Call" -> "calling";
      default -> "folding";
    };
  }

  private static String capital(String s) {
    return Character.toUpperCase(s.charAt(0)) + s.substring(1);
  }

  static String explain(
      Hand h,
      List<Option> options,
      Option played,
      Option best,
      Analysis a,
      boolean closed,
      double odds) {
    var seat = h.seats[h.hero];
    int call = h.owed(seat), pot = h.contestable(seat);
    boolean ends = closed || h.round == 3 && h.live() == 2;
    if (h.settings.pushFold() && h.hero == 0) {
      var jam = options.getLast();
      double whenCalled = 2 * h.settings.depth() * a.rangeEquity() - (h.settings.depth() - .5);
      return "A shove wins 1.5 BB when the big blind folds ("
          + percent(jam.folds())
          + "). When called, you have "
          + percent(a.rangeEquity())
          + " equity, worth "
          + signed(whenCalled)
          + " from this decision. Overall, shoving is worth "
          + signed(jam.ev())
          + " compared with folding. The 0.5 BB blind is already in the pot.";
    }
    var passive =
        options.stream()
            .filter(o -> o.total() == 0 && !o.action().equals("Fold"))
            .findFirst()
            .orElseThrow();
    List<String> lines = new ArrayList<>();
    if (call > 0) {
      if (closed && h.live() == 3) {
        lines.add(
            "Calling "
                + bb(call)
                + " BB ends the betting. Your three-way showdown equity is "
                + percent(a.rangeEquity())
                + ". The call is worth "
                + signed(passive.ev())
                + " after accounting for each pot you can win.");
      } else if (ends) {
        lines.add(
            "The "
                + bb(call)
                + " BB call closes the action. You need "
                + percent(odds)
                + " of the "
                + bb(pot + call)
                + " BB pot to break even. Your equity against this range is "
                + percent(a.rangeEquity())
                + ".");
      } else if (h.live() > 2) {
        lines.add(
            "You face "
                + (h.live() - 1)
                + " opponents. A "
                + bb(call)
                + " BB call needs "
                + percent(odds)
                + " equity if no one else puts in chips.");
      } else {
        double noMoreBets = (a.rangeEquity() * (pot + call) - call) / 10.;
        lines.add(
            "It costs "
                + bb(call)
                + " BB to play for "
                + bb(pot + call)
                + " BB. You need "
                + percent(odds)
                + " equity if betting stops here.");
        if ((best == passive || played == passive || best.action().equals("Fold"))
            && abs(noMoreBets - passive.ev()) > .05) {
          lines.add(
              "The call is worth "
                  + signed(noMoreBets)
                  + " if both players check it down. Including later bets, the estimate is "
                  + signed(passive.ev())
                  + ".");
        }
      }
    } else if (Arrays.stream(h.seats).noneMatch(o -> o != seat && o.ready() && o.pending)) {
      lines.add(
          switch (h.round) {
            case 3 -> "Checking takes the hand to showdown.";
            case 2 -> "Checking lets you see the river for free.";
            case 1 -> "Checking lets you see the turn for free.";
            default -> "Checking lets you see the flop for free.";
          });
    }
    if ((h.round == 1 || h.round == 2) && !closed) {
      var draw = HandReading.draws(seat.cards[0], seat.cards[1], h.board());
      if (draw.cards() > 0) {
        String kind =
            draw.flush() && draw.ranks() > 0
                ? "a straight or flush"
                : draw.flush() ? "a flush" : "a straight";
        lines.add(
            "You can make "
                + kind
                + " on "
                + draw.cards()
                + " of the "
                + (50 - h.board().length)
                + " unseen cards.");
      }
    }
    if (best.total() > 0 && best.folds() >= .001) {
      String who = h.live() == 2 ? "your opponent folds" : "everyone folds";
      String what = best.action().equals("Bet") ? "bet " : "raise to ";
      lines.add(
          "If you "
              + what
              + bb(best.total())
              + " BB, "
              + who
              + " about "
              + percent(best.folds())
              + " of the time in this model.");
    }
    Option other = played;
    if (played == best)
      other =
          options.stream()
              .filter(o -> o != best)
              .max(Comparator.comparingDouble(Option::ev))
              .orElseThrow();
    double gap = best.ev() - other.ev();
    if (gap < .005)
      lines.add(capital(name(best)) + " and " + name(other) + " have nearly identical EV.");
    else if (a.uncertain() || other.gapError() > 0 && gap <= 1.96 * other.gapError())
      lines.add(
          capital(name(best))
              + " leads "
              + name(other)
              + " by "
              + chips(gap)
              + ", but the sample is too noisy to pick a clear winner.");
    else if (best.action().equals("Fold"))
      lines.add(
          capital(name(other))
              + " loses an estimated "
              + chips(gap)
              + " on average. Folding costs nothing more.");
    else
      lines.add(
          capital(name(best))
              + " is worth about "
              + chips(gap)
              + " more than "
              + name(other)
              + ".");
    return String.join(" ", lines);
  }
}
