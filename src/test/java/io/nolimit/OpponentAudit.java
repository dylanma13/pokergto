package io.nolimit;

import java.util.*;

/**
 * Exercise public, full-hand bot behavior against scripted players. The scripts are controlled
 * stress conditions, not a model of human play. Probe the learned model on fixed situations before
 * and after each block.
 */
public final class OpponentAudit {
  private enum Script {
    TIGHT(.78, .05),
    STICKY(.07, .05),
    PRESSURE(.08, .64);
    final double fold, raise;

    Script(double fold, double raise) {
      this.fold = fold;
      this.raise = raise;
    }
  }

  private final PlayerModel model = new PlayerModel();
  private final TableReads reads = new TableReads();
  private int checks, decisions, showdowns, botMoves;
  private final String style;
  private final int players;
  private final SplittableRandom rng;

  private OpponentAudit(String style, int players, long seed) {
    this.style = style;
    this.players = players;
    rng = new SplittableRandom(seed);
  }

  private double foldRate() {
    return (model.counts[0] + 3.) / (10 + model.observations - checks);
  }

  private double aggression() {
    return (model.counts[2] + 3.) / (10 + model.observations);
  }

  private void play(Script script) {
    var config =
        new Settings(
            "Hand",
            players,
            players == 2 ? "BTN" : "UTG",
            100,
            100,
            style,
            "Random",
            "Random",
            "",
            "",
            10);
    var h = new Hand(config, rng.nextLong(), aggression(), foldRate(), model, -1, reads);
    while (!h.done) {
      if (h.turn != h.hero || h.step > 200) throw new AssertionError(h.log);
      var actor = h.seats[h.hero];
      int due = h.owed(actor), total = 0;
      var tree = new TreeState(h);
      if (tree.due() != due || tree.canRaise() != h.canRaise(actor))
        throw new AssertionError(h.log);
      String move;
      if (due > 0 && rng.nextDouble() < script.fold) move = "Fold";
      else if (h.canRaise(actor) && rng.nextDouble() < script.raise) {
        move = h.price == 0 ? "Bet" : "Raise";
        int size =
            h.round == 0 && h.raises == 0 ? 25 : h.price + (int) Math.round(.75 * (h.pot() + due));
        if (script == Script.PRESSURE && rng.nextDouble() < .25) size = actor.street + actor.stack;
        total = Math.clamp(size, actor.street + h.minCost(actor), actor.street + actor.stack);
      } else if (due == 0) {
        move = "Check";
        checks++;
      } else move = "Call";
      reads.observe(h, move, total);
      model.observe(h, move);
      h.foldRate = foldRate();
      h.aggression = aggression();
      h.act(move, total);
      int step = h.step;
      h.advance();
      botMoves += h.step - step;
      decisions++;
    }
    if (h.showdown) {
      showdowns++;
      if (Arrays.stream(h.seats).mapToInt(s -> s.initial - s.stack).sum() != 0)
        throw new AssertionError("Unbalanced pot");
    }
  }

  private void report(Script script, int n) {
    // BB has the option to bluff after a limp. Measure a weak hand at
    // controlled equity to isolate size and action selection.
    var spot =
        new Hand(
            new Settings("Hand", 2, "BTN", 100, 100, style, "Random", "Random", "", "", 10),
            17,
            aggression(),
            foldRate(),
            model,
            -1,
            reads);
    spot.act("Call", 0);
    spot.seats[1].cards = Cards.parse("7d 3h");
    double bluff = OpponentPolicy.decide(spot, .31, new SplittableRandom(12)).raise();

    var jam = SolverAudit.shove(100);
    jam.seats[1].profile = style;
    jam.seats[1].cards = Cards.parse("Jh Jd");
    jam.model = model;
    jam.reads = reads;
    jam.aggression = aggression();
    jam.foldRate = foldRate();
    double equity = OpponentPolicy.equity(jam, Ranges.forOpponent(jam));
    double call = 1 - OpponentPolicy.decide(jam, equity, new SplittableRandom(12)).fold();
    if (!Double.isFinite(bluff + equity + call) || model.observations != decisions)
      throw new AssertionError();
    System.out.printf(
        Locale.ROOT,
        "%s,%d,%s,%d,%d,%d,%d,%.7f,%.7f,%.7f%n",
        style,
        players,
        script,
        n,
        decisions,
        botMoves,
        showdowns,
        bluff,
        equity,
        call);
  }

  public static void main(String[] args) {
    int count = Integer.parseInt(args[0]);
    int repeats = Integer.parseInt(args[1]);
    System.out.println(
        "opponent,players,script,hands,decisions,bot_actions,showdowns,limp_attack,jj_equity,jj_call");
    for (String style : Settings.PROFILES)
      if (!style.equals("GTO"))
        for (int seats : new int[] {2, 6})
          for (Script script : Script.values()) {
            var audit = new OpponentAudit(style, seats, 7412643);
            audit.report(script, 0);
            for (int block = 1; block <= repeats; block++) {
              for (int hand = 0; hand < count; hand++) audit.play(script);
              audit.report(script, block * count);
            }
          }
  }
}
