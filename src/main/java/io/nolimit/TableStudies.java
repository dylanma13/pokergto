package io.nolimit;

import static java.lang.Math.*;

import java.util.*;

/** Solve a public preflop configuration once, then condition on each starting class. */
final class TableStudies {
  record Cell(
      double equity, double fold, double passive, double raise, List<Coach.Option> options) {}

  record Chart(
      int live,
      int iterations,
      int rollouts,
      int call,
      int pot,
      Map<String, Cell> cells,
      Double gap) {}

  record Spot(int players, String position, int depth, String spot) {
    Settings config() {
      if (position == null || "Random".equals(position) || spot == null || "Random".equals(spot))
        throw new IllegalArgumentException("Choose a seat and action.");
      var config =
          new Settings(
              "Drill", players, position, depth, depth, "GTO", "Preflop", spot, "", "", 10);
      config.validate();
      return config;
    }
  }

  // Keep the working set small on a personal laptop. Public parameters only.
  private final Map<Spot, Chart> cache = new LinkedHashMap<>(16, .75f, true);

  synchronized Chart chart(Spot spot) {
    var config = spot.config();
    Chart result = cache.get(spot);
    if (result != null) return result;
    result = compute(config);
    if (cache.size() >= 16) cache.remove(cache.keySet().iterator().next());
    cache.put(spot, result);
    return result;
  }

  static Chart compute(Settings config) {
    var h = new Hand(config, 8191, .3, .3);

    if (config.pushFold()) return PushFold.at(config.depth()).chart(h);
    int training = 24000, samples = 768;
    var workers = GameSearch.parallel(h, 0, training);
    var entries = new ArrayList<>(Ranges.representatives().entrySet());
    Cell[] computed = new Cell[entries.size()];
    var cells = new LinkedHashMap<String, Cell>();
    SolverPool.each(
        workers.length,
        lane -> {
          var search = workers[lane];
          for (int i = lane; i < entries.size(); i += workers.length) {
            var entry = entries.get(i);
            var estimate = search.evaluate(entry.getValue(), samples, 0);
            if (h.live() == 2) {
              var ranges = search.ranges;
              int other = ranges.actors[0] == h.hero ? ranges.actors[1] : ranges.actors[0];
              estimate =
                  estimate.withEquity(
                      PreflopEquity.measure(entry.getValue(), ranges.seats[other]).weighted());
            }
            var options = estimate.lines().stream().map(l -> Coach.option(h, l)).toList();
            double fold = 0, passive = 0, raise = 0;
            for (var o : options) {
              if (o.action().equals("Fold")) fold += o.frequency();
              else if (o.total() == 0) passive += o.frequency();
              else raise += o.frequency();
            }
            computed[i] = new Cell(estimate.equity(), fold, passive, raise, options);
          }
        });
    for (int i = 0; i < entries.size(); i++) cells.put(entries.get(i).getKey(), computed[i]);
    return new Chart(h.live(), training, samples, h.owed(h.seats[h.hero]), h.pot(), cells, null);
  }
}
