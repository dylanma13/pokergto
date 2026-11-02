package io.nolimit;

final class Insights {
  record Context(
      int players,
      int live,
      String style,
      String spot,
      String mode,
      String focus,
      boolean uncertain,
      boolean replay,
      boolean exploit,
      int raises,
      boolean firstInStreet,
      boolean flopCbetOpportunity,
      boolean showdown,
      boolean preflopInitiator,
      int opponentDepth,
      int tolerance) {
    static Context capture(Hand h, Coach.Report feedback) {
      var player = h.seats[h.hero];
      int opponent = -1, lastOpen = -1;
      boolean first = true;
      for (var e : h.actions) {
        if (e.round() == h.round && e.seat() == h.hero) first = false;
        if (e.move().equals("Bet") || e.move().equals("Raise")) {
          if (e.round() == 0) lastOpen = e.seat();
          if (e.seat() != h.hero && !h.seats[e.seat()].folded) opponent = e.seat();
        }
      }
      if (opponent < 0 && h.live() == 2)
        for (int i = 0; i < h.seats.length; i++)
          if (i != h.hero && !h.seats[i].folded) opponent = i;
      String style = opponent < 0 ? h.settings.profile() : h.seats[opponent].profile;
      String situation =
          h.raises == 0
              ? "Unopened"
              : h.raises == 1 ? "Facing bet" : h.raises == 2 ? "3-bet" : "4-bet";
      var analysis = feedback.analysis();
      return new Context(
          h.seats.length,
          h.live(),
          style,
          h.settings.pushFold() ? h.settings.spot() : situation,
          h.settings.mode(),
          analysis == null ? "Legacy review" : analysis.focus(),
          analysis != null && analysis.uncertain(),
          h.replay,
          h.settings.exploit(),
          h.raises,
          first,
          h.round == 1 && first && h.owed(player) == 0 && lastOpen == h.hero,
          false,
          lastOpen == h.hero,
          h.settings.opponentDepth(),
          h.settings.tolerance());
    }

    Context finished(boolean reveal) {
      return new Context(
          players,
          live,
          style,
          spot,
          mode,
          focus,
          uncertain,
          replay,
          exploit,
          raises,
          firstInStreet,
          flopCbetOpportunity,
          reveal,
          preflopInitiator,
          opponentDepth,
          tolerance);
    }
  }

  record Learning(
      long moves,
      long correct,
      double logLoss,
      double baseline,
      double influence,
      long[] counts,
      java.util.List<TableReads.Read> reads) {}
}
