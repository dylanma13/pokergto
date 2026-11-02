package io.nolimit;

import static java.lang.Math.*;

import java.util.*;

/**
 * External-sampling regret minimization over a bounded hold'em tree. A training traversal samples
 * chance and all non-traversers, and evaluates every available move at the traverser's nodes. Nodes
 * merge similar public situations (imperfect recall). Exploit mode locks rivals to profile-based
 * response policies.
 */
final class GameSearch {
  static final int FOLD = 0, PASS = 1, RAISE = 2;
  static final int BINS = 14;

  record Line(
      int action, double frequency, double ev, double stderr, double foldThrough, double gapError) {
    Line(int action, double frequency, double ev, double stderr, double foldThrough) {
      this(action, frequency, ev, stderr, foldThrough, 0);
    }
  }

  record Estimate(
      List<Line> lines,
      double equity,
      int samples,
      int iterations,
      int states,
      int streetMask,
      double drift,
      List<Ranges.Summary> ranges) {
    Estimate withEquity(double share) {
      return new Estimate(lines, share, samples, iterations, states, streetMask, drift, ranges);
    }
  }

  static final class Node {
    final double[] regrets, average, strategy;
    final double[] prior;
    final boolean continuation;
    int visits;

    Node(double[] prior) {
      this(prior, false);
    }

    Node(double[] prior, boolean continuation) {
      this.continuation = continuation;
      this.prior = prior;
      strategy = prior.clone();
      regrets = new double[prior.length];
      average = new double[prior.length];
    }

    void update(double[] u, double weight) {
      update(u, weight, 1);
    }

    void update(double[] u, double weight, double chance) {
      double mean = 0, total = 0;
      for (int i = 0; i < strategy.length; i++) mean += u[i] * strategy[i];
      for (int i = 0; i < strategy.length; i++) {
        if (prior[i] == 0) continue;
        average[i] += weight * chance * strategy[i];
        total += (regrets[i] = max(0, regrets[i] + (u[i] - mean) * chance));
      }
      visits++;
      adapt(total);
    }

    void adapt(double total) {
      // Fade the prior as samples accumulate. Rare responses fall back to the
      // same prior used at initialization, never to unrestricted random bets.
      double mass = continuation ? 90. : 1.5;
      double mix = mass / (visits + mass);
      for (int i = 0; i < strategy.length; i++)
        strategy[i] = total < 1e-10 ? prior[i] : mix * prior[i] + (1 - mix) * regrets[i] / total;
    }

    void freeze() {
      double sum = 0;
      for (double x : average) sum += x;
      if (sum > 0) for (int i = 0; i < strategy.length; i++) strategy[i] = average[i] / sum;
    }

    int sample(double u) {
      for (int a = 0; a < strategy.length; a++) if ((u -= strategy[a]) < 0) return a;
      for (int a = strategy.length - 1; a >= 0; a--) if (strategy[a] > 0) return a;
      throw new IllegalStateException("No legal actions");
    }
  }

  private final TreeState root;
  private final TreeState[] frames;
  private final double[][] payoffs;
  final Ranges ranges;
  private final int hero;
  private final int[] grid;
  private final double[][] riverStrength = new double[52][];
  private final boolean headsUpTurn;
  private FlopRunouts completeFlop;
  private final Map<Integer, Node> fallbacks = new HashMap<>();
  private final SplittableRandom rng;
  private final String[] profiles;
  private final boolean exploit;
  private final int[] privatePair, rank, board = new int[5];
  private final int[][] prefix = {new int[0], new int[3], new int[4], new int[5]};
  private final double[][] strengths;
  private Map<Integer, Node> nodes = new HashMap<>();
  private final Node[] roots = new Node[64];
  private final long seed;
  private int trained, visited;
  private double weight, chance;
  private double[][] mid;
  private boolean evaluating;

  GameSearch(Hand hand, long salt) {
    this(hand, salt, hand.settings.exploit());
  }

  GameSearch(Hand hand, long salt, boolean exploit) {
    this(hand, salt, exploit, 0);
  }

  GameSearch(Hand hand, long salt, boolean exploit, int extra) {
    this(hand, salt, exploit, extra, new Ranges(hand, hand.turn, exploit));
  }

  private GameSearch(Hand hand, long salt, boolean exploit, int extra, Ranges distribution) {
    root = new TreeState(hand);
    headsUpTurn = root.round == 2 && hand.live() == 2;
    hero = hand.turn;
    this.exploit = exploit;
    int[] base = root.rootActions();
    if (extra > 0 && Arrays.binarySearch(base, extra) < 0) {
      grid = Arrays.copyOf(base, base.length + 1);
      grid[base.length] = extra;
      Arrays.sort(grid);
    } else grid = base;
    profiles = Arrays.stream(hand.seats).map(s -> s.profile).toArray(String[]::new);
    seed = 0xCFA123L + salt + Arrays.hashCode(hand.board()) * 971L + 31L * root.price + root.pot;
    rng = new SplittableRandom(seed);
    ranges = distribution;
    privatePair = new int[root.n];
    rank = new int[root.n];
    strengths = new double[4][root.n];
    // Each street needs <= three full orbits (opening action + two raises).
    int depth = root.n * 3 * 4 + 6;
    frames = new TreeState[depth];
    payoffs = new double[depth][max(grid.length, 3)];
    for (int i = 0; i < depth; i++) frames[i] = new TreeState(root);
  }

  private void deal(SplittableRandom random, int known) {
    chance = ranges.deal(random, known, privatePair, board);
    for (int r = root.round + 1; r <= 3; r++) {
      System.arraycopy(board, 0, prefix[r], 0, r + 2);
      Arrays.fill(strengths[r], -1);
    }
    for (int i : ranges.actors) {
      int p = privatePair[i];
      strengths[root.round][i] = ranges.strength[p];
      rank[i] = Cards.score(p / 52, p % 52, board);
    }
  }

  /**
   * Uses only the board visible at this node. A cheap percentile against fresh legal pairs is
   * cached for all paths through this sample.
   */
  private double strength(int street, int seat) {
    double stored = strengths[street][seat];
    if (stored >= 0) return stored;
    int p = privatePair[seat], a = p / 52, b = p % 52;
    if (completeFlop != null) {
      int group =
          street == 2 ? completeFlop.turn(board[3], p) : completeFlop.river(board[3], board[4], p);
      return strengths[street][seat] = (group + .5) / BINS;
    }
    if (headsUpTurn && street == 3) return strengths[street][seat] = riverTable(board[4])[p];
    int[] shown = prefix[street];
    int score = Cards.score(a, b, shown);
    long dead = Ranges.mask(shown) | Ranges.bits(p);
    long state = (dead * 0x9E3779B97F4A7C15L) ^ 0x875db41a79L;
    int sum = 0;
    for (int i = 0; i < 24; i++) {
      int x, y;
      do {
        state = state * 6364136223846793005L + 1;
        x = (int) ((state >>> 32) % 52);
      } while ((dead & (1L << x)) != 0);
      do {
        state = state * 6364136223846793005L + 1;
        y = (int) ((state >>> 32) % 52);
      } while (y == x || (dead & (1L << y)) != 0);
      sum += 1 + Integer.compare(score, Cards.score(x, y, shown));
    }
    double eq = sum / 48.;
    if (street < 3) {
      // Give draws a share of their unseen-card potential without peeking at
      // the sampled turn or river.
      int outs = (score >>> 20) >= 4 ? 0 : HandReading.draws(a, b, shown).cards();
      // Probability of at least one direct completion. Overlapping cards
      // (e.g. the suited end of an open-ender) count only once.
      double improve = street == 1 ? 1 - (47. - outs) * (46. - outs) / (47 * 46) : outs / 46.;
      eq = (.85 * eq + .075) * (1 - improve) + improve * .93;
    }
    return strengths[street][seat] = eq;
  }

  private double[] riverTable(int card) {
    if (riverStrength[card] == null) {
      int[] complete = Arrays.copyOf(ranges.board, 5);
      complete[4] = card;
      riverStrength[card] = BoardEquity.compute(complete);
    }
    return riverStrength[card];
  }

  static int bucket(double eq, int round) {
    return round == 0 ? clamp((int) ((eq - .29) * 45), 0, 26) : clamp((int) (eq * 32), 0, 31);
  }

  private Node rootNode(double eq) {
    int b = bucket(eq, root.round);
    Node node = roots[b];
    if (node == null) {
      double[] prior = new double[grid.length];
      int passive = grid[0] < 0 ? 1 : 0;
      if (passive == 1) prior[0] = .30;
      prior[passive] = .45;
      for (int a = passive + 1; a < grid.length; a++) prior[a] = .25 / (grid.length - passive - 1);
      double sum = Arrays.stream(prior).sum();
      for (int i = 0; i < prior.length; i++) prior[i] /= sum;
      roots[b] = node = new Node(prior);
    }
    return node;
  }

  /**
   * A compressed information set includes the acting seat, street, its own equity bin, pressure,
   * active count, action permissions and relative position.
   */
  static int bin(double eq) {
    return min(BINS - 1, (int) (eq * BINS));
  }

  private Node node(TreeState s, int raise) {
    int due = s.due(), i = s.turn, k = Integer.bitCount(s.live);
    double odds = (double) due / (s.pot + due);
    double eq = strength(s.round, i);
    int bin = s.round == 0 ? clamp((int) ((eq - .29) * 26), 0, BINS - 1) : bin(eq);
    int pressure = due == 0 ? 0 : odds < .19 ? 1 : odds < .29 ? 2 : odds < .38 ? 3 : 4;
    boolean last = (s.pending & ~(1 << i)) == 0;
    int leverage =
        s.round == 0 && s.lastRatio > 32
            ? 4
            : s.round == 0 && s.lastRatio > 12
                ? 3
                : s.lastRatio > 5 ? 2 : s.lastRatio > 1.6 ? 1 : 0;
    boolean defend = s.round == 0 && last && s.street[i] >= 10;
    int aggressions = min(3, s.aggressions + (s.originRound == s.round ? s.priorRaises : 0));
    // Mixed-radix key. Preserve every field size from heads-up through nine seats.
    int key = s.round * 9 + i;
    key = key * BINS + bin;
    key = key * 5 + pressure;
    key = key * 8 + k - 2;
    key = key * 4 + aggressions;
    key = key * 5 + leverage;
    key = key * 2 + (last ? 1 : 0);
    key = key * 2 + (raise > 0 ? 1 : 0);
    key = key * 2 + (defend ? 1 : 0);
    key = key * 2 + (due == s.chips[i] - s.paid[i] ? 1 : 0);
    Node node = nodes.get(key);
    if (node == null && evaluating) node = fallbacks.get(key);
    if (node == null) {
      String style = exploit && i != hero ? profiles[i] : "GTO";
      double[] prior =
          ContinuationPolicy.prior(
              style, s.round, bin, k, pressure, raise > 0, last, defend, aggressions, leverage);
      node = new Node(prior, true);
      if (evaluating) fallbacks.put(key, node);
      else nodes.put(key, node);
    }
    return node;
  }

  void train(int count) {
    if (trained != 0 || count < 2)
      throw new IllegalArgumentException("Choose a fresh solve and at least two iterations.");
    run(1, count / 2, count);
    saveMidpoint();
    run(count / 2 + 1, count, count);
    freeze(count);
  }

  private void run(int start, int end, int count) {
    for (int iteration = start; iteration <= end; iteration++) {
      deal(rng, -1);
      int traverser = exploit ? hero : ranges.actors[(iteration - 1) % ranges.actors.length];
      weight = max(0, iteration - count / 5);
      walk(root, 0, traverser);
    }
  }

  private void saveMidpoint() {
    mid = new double[roots.length][];
    for (int i = 0; i < roots.length; i++) if (roots[i] != null) mid[i] = roots[i].average.clone();
  }

  private void freeze(int count) {
    trained = count;
    for (Node n : nodes.values()) n.freeze();
    for (Node n : roots) if (n != null) n.freeze();
    evaluating = true;
  }

  static final int LANES = 4;

  record Checkpoint(int iterations, double fold, double passive, double raise, Double gap) {}

  final List<Checkpoint> trace = new ArrayList<>();

  static Checkpoint mix(int t, int[] actions, double[] probabilities, Double gap) {
    double fold = 0, passive = 0, raise = 0;
    for (int a = 0; a < actions.length; a++) {
      if (actions[a] < 0) fold += probabilities[a];
      else if (actions[a] == 0) passive += probabilities[a];
      else raise += probabilities[a];
    }
    double mass = fold + passive + raise;
    return new Checkpoint(t, fold / mass, passive / mass, raise / mass, gap);
  }

  // Four fixed streams make results independent of pool size and scheduling.
  // Share root regrets at barriers. Deeper tables evolve independently, then
  // pool their accumulated strategy mass (not four equally weighted EVs).
  static GameSearch[] parallel(Hand h, int extra, int count) {
    if (count < 32 || count % 32 != 0)
      throw new IllegalArgumentException("Invalid training budget.");
    var lanes = new GameSearch[LANES];
    lanes[0] = new GameSearch(h, 0, h.settings.exploit(), extra);
    GameSearch first = lanes[0];
    for (int i = 1; i < LANES; i++)
      lanes[i] = new GameSearch(h, i * 1000003L, first.exploit, extra, new Ranges(first.ranges));
    int[] hole = h.seats[h.turn].cards;
    double eq = first.ranges.strength[Ranges.pair(hole[0], hole[1])];
    if (h.live() == 2 && h.round == 1 && h.settings.deep()) {
      var runouts = new FlopRunouts(h.board());
      for (var lane : lanes) lane.completeFlop = runouts;
    }
    int perLane = count / LANES;
    for (int epoch = 1; epoch <= 8; epoch++) {
      final int end = epoch * perLane / 8;
      SolverPool.each(LANES, i -> lanes[i].run(end - perLane / 8 + 1, end, perLane));
      for (int b = 0; b < first.roots.length; b++) {
        Node merged = combinedRoot(lanes, b);
        if (merged == null) continue;
        for (var lane : lanes) {
          Node local = lane.roots[b];
          if (local == null) local = lane.roots[b] = new Node(merged.prior);
          double mass = 0;
          for (int a = 0; a < local.regrets.length; a++)
            mass += (local.regrets[a] = merged.regrets[a] / LANES);
          local.adapt(mass);
        }
        if (epoch == 4) {
          if (first.mid == null) first.mid = new double[first.roots.length][];
          first.mid[b] = merged.average.clone();
        }
        if (epoch == 8) first.roots[b] = merged;
      }
      if (epoch % 2 == 0) {
        int b = bucket(eq, first.root.round);
        Node selected = epoch == 8 ? first.roots[b] : combinedRoot(lanes, b);
        if (selected != null && Arrays.stream(selected.average).sum() > 0)
          first.trace.add(mix(end * LANES, first.grid, selected.average, null));
      }
    }
    for (int i = 1; i < LANES; i++) {
      first.visited |= lanes[i].visited;
      for (var entry : lanes[i].nodes.entrySet()) {
        Node old = first.nodes.putIfAbsent(entry.getKey(), entry.getValue());
        if (old != null) addMass(old, entry.getValue());
      }
    }
    first.freeze(count);
    first.nodes = Collections.unmodifiableMap(first.nodes);
    for (int i = 1; i < LANES; i++) {
      var lane = lanes[i];
      lane.nodes = first.nodes;
      System.arraycopy(first.roots, 0, lane.roots, 0, first.roots.length);
      lane.trained = count;
      lane.evaluating = true;
      lane.mid = first.mid;
      lane.visited = first.visited;
    }
    return lanes;
  }

  private static Node combinedRoot(GameSearch[] lanes, int b) {
    Node combined = null;
    for (var worker : lanes) {
      Node node = worker.roots[b];
      if (node == null) continue;
      if (combined == null) combined = new Node(node.prior);
      addMass(combined, node);
    }
    return combined;
  }

  private static void addMass(Node dest, Node source) {
    for (int i = 0; i < dest.regrets.length; i++) {
      dest.regrets[i] += source.regrets[i];
      dest.average[i] += source.average[i];
    }
    dest.visits += source.visits;
  }

  private double walk(TreeState s, int depth, int traverser) {
    visited |= 1 << s.round;
    int raise = depth == 0 ? 0 : s.continuationTarget();
    Node node = depth == 0 ? rootNode(strength(s.round, s.turn)) : node(s, raise);
    if (s.turn != traverser) {
      int a = node.sample(rng.nextDouble());
      int action = depth == 0 ? grid[a] : (a == FOLD ? -1 : a == PASS ? 0 : raise);
      return branch(s, depth, traverser, action);
    }
    double[] u = payoffs[depth];
    double ev = 0;
    for (int a = 0; a < node.strategy.length; a++) {
      int action = depth == 0 ? grid[a] : (a == FOLD ? -1 : a == PASS ? 0 : raise);
      boolean legal =
          depth == 0 || a == PASS || a == FOLD && s.due() > 0 || a == RAISE && raise != 0;
      u[a] = legal ? branch(s, depth, traverser, action) : Double.NEGATIVE_INFINITY;
      if (legal) ev += node.strategy[a] * u[a];
    }
    // Illegal moves get the current EV and therefore no regret.
    for (int a = 0; a < node.strategy.length; a++) if (!Double.isFinite(u[a])) u[a] = ev;
    node.update(u, weight, chance);
    return ev;
  }

  private double branch(TreeState parent, int depth, int target, int action) {
    TreeState next = frames[depth];
    next.copy(parent);
    boolean more = next.step(action);
    if (!more || (next.live & (1 << target)) == 0)
      return next.payoff(target, rank, root.paid[target]);
    return walk(next, depth + 1, target);
  }

  /**
   * Independent policy evaluation with paired board samples across sizes. This phase never updates
   * regrets. An off-grid move gets its own rollout.
   */
  private double evaluateAction(int action, long stream, double[] folds, int index) {
    // Every candidate starts the same stream on this deal. One longer
    // continuation must not shift subsequent deals out of alignment.
    SplittableRandom random = new SplittableRandom(stream);
    TreeState s = frames[0];
    s.copy(root);
    boolean more = s.step(action);
    boolean foldedToBet = action > 0;
    while (more && (s.live & (1 << hero)) != 0) {
      int raise = s.continuationTarget();
      int choice = node(s, raise).sample(random.nextDouble());
      if (choice != FOLD) foldedToBet = false;
      more = s.step(choice == FOLD ? -1 : choice == PASS ? 0 : raise);
    }
    if (foldedToBet && s.live == (1 << hero)) folds[index] += chance;
    return s.payoff(hero, rank, root.paid[hero]);
  }

  Estimate evaluate(int[] hole, int samples, int custom) {
    if (!evaluating) throw new IllegalStateException("Train first");
    int pair = Ranges.pair(hole[0], hole[1]);
    double eq = ranges.strength[pair];
    Node node = rootNode(eq);
    int[] actions = grid;
    if (custom > 0 && Arrays.binarySearch(grid, custom) < 0) {
      actions = Arrays.copyOf(grid, grid.length + 1);
      actions[grid.length] = custom;
    }
    int n = actions.length;
    var exact = new PreflopTerminal[n];
    if (root.round == 0 && ranges.actors.length == 2)
      for (int i = 0; i < n; i++)
        exact[i] =
            PreflopTerminal.evaluate(
                root,
                actions[i],
                pair,
                ranges,
                (response, p) -> {
                  strengths[0][response.turn] = ranges.strength[p];
                  return node(response, 0).strategy[FOLD];
                });
    var stats = new ActionValues(n);
    double[] ev = stats.mean;
    double[] folds = new double[n];
    double share = 0;
    var random = new SplittableRandom(seed + pair * 8189L + 112358);
    var policyRandom = new SplittableRandom(seed + pair * 5837L + 4291);
    double[] sample = new double[n];
    ranges.resetOrder();
    double[] values = new double[n];
    Node resolve = new Node(node.strategy.clone());
    for (int i = 0; i < grid.length; i++) if (resolve.prior[i] == 0) resolve.prior[i] = 1e-8;
    for (int t = 0; t < samples; t++) {
      deal(random, pair);
      int ties = 0, best = 0;
      for (int seat : ranges.actors) best = max(best, rank[seat]);
      if (rank[hero] == best) {
        for (int seat : ranges.actors) if (rank[seat] == best) ties++;
        share += chance / ties;
      }
      long stream = policyRandom.nextLong();
      for (int a = 0; a < n; a++) {
        double v =
            sample[a] =
                exact[a] == null ? evaluateAction(actions[a], stream, folds, a) : exact[a].value();
        values[a] += v * chance;
      }
      stats.add(sample, chance);
      if ((t + 1) % 64 == 0 || t == samples - 1) {
        resolve.update(values, t + 1);
        Arrays.fill(values, 0);
      }
    }
    resolve.freeze();
    // Reduce the variance of a finite local resolve by running another
    // regret-matching pass against fixed continuation value estimates.
    Node response = new Node(resolve.strategy.clone());
    for (int i = 0; i < grid.length; i++) if (response.prior[i] == 0) response.prior[i] = 1e-8;
    double[] shrunk = new double[n];
    for (int a = 0; a < grid.length; a++) {
      double error = stats.error(a);
      shrunk[a] = ev[a] - .4 * error;
    }
    for (int i = 1; i <= 28; i++) response.update(shrunk, i);
    response.freeze();
    int best = 0;
    for (int i = 1; i < n; i++) if (ev[i] > ev[best]) best = i;
    double[] gap = new double[n], mix = new double[n];
    double mass = 0;
    for (int i = 0; i < n; i++) {
      if (i != best) gap[i] = stats.gapError(i, best);
      if (i >= grid.length) continue;
      // Local regret matching needs exploration, but its training floor shouldn't
      // tell a player to fold a clear winner. Suppress only clearly inferior moves
      // in the final response, keeping their values available for comparison.
      double difference = ev[best] - ev[i];
      double margin = Coach.indifference(root.pot);
      if (difference > max(margin, 2.58 * gap[i]) && best < grid.length) continue;
      mix[i] = .08 * node.strategy[i] + .32 * resolve.strategy[i] + .60 * response.strategy[i];
      mass += mix[i];
    }
    var lines = new ArrayList<Line>();
    for (int i = 0; i < n; i++)
      lines.add(
          new Line(
              actions[i],
              mass > 0 ? mix[i] / mass : i == best ? 1 : 0,
              ev[i],
              stats.error(i),
              exact[i] == null ? folds[i] / stats.mass() : exact[i].folds(),
              gap[i]));
    return finish(lines, share / stats.mass(), samples, pair, node, eq);
  }

  private Estimate finish(
      List<Line> lines, double equity, int samples, int pair, Node node, double eq) {
    List<Ranges.Summary> summaries = new ArrayList<>();
    double drift = 0;
    int bucket = bucket(eq, root.round);
    if (mid[bucket] != null) {
      double sum = Arrays.stream(mid[bucket]).sum();
      if (sum > 0)
        for (int i = 0; i < grid.length; i++)
          drift += abs(mid[bucket][i] / sum - node.strategy[i]) * .5;
    }
    for (int s : ranges.actors)
      if (s != hero) summaries.add(ranges.seats[s].summarize(seatFor(s), pair));
    return new Estimate(lines, equity, samples, trained, nodes.size(), visited, drift, summaries);
  }

  static Estimate enumerateFlop(GameSearch[] lanes, int[] hole) {
    GameSearch first = lanes[0];
    if (first.completeFlop == null || !first.evaluating)
      throw new IllegalStateException("Train the deep flop first.");
    int opponent =
        first.ranges.actors[0] == first.hero ? first.ranges.actors[1] : first.ranges.actors[0];
    var deals = new FlopEvaluation(first.completeFlop, first.ranges, opponent, hole);
    int pair = Ranges.pair(hole[0], hole[1]), n = first.grid.length;
    double strength = first.ranges.strength[pair];
    var node = first.rootNode(strength);
    double[][] values = new double[lanes.length][n], folds = new double[lanes.length][n];
    SolverPool.each(
        lanes.length,
        i -> {
          var worker = lanes[i];
          worker.strengths[1][worker.hero] = strength;
          deals.each(
              i,
              lanes.length,
              (weight, f, t1, t2, r1, r2, winner) -> {
                worker.strengths[1][opponent] = (f + .5) / BINS;
                worker.strengths[2][worker.hero] = (t1 + .5) / BINS;
                worker.strengths[2][opponent] = (t2 + .5) / BINS;
                worker.strengths[3][worker.hero] = (r1 + .5) / BINS;
                worker.strengths[3][opponent] = (r2 + .5) / BINS;
                worker.accumulate(opponent, winner, weight, values[i], folds[i]);
              });
        });
    for (int i = 1; i < lanes.length; i++)
      for (int a = 0; a < n; a++) {
        values[0][a] += values[i][a];
        folds[0][a] += folds[i][a];
      }
    return first.exactLines(
        values[0], folds[0], deals.equity(), FlopEvaluation.OUTCOMES, pair, node);
  }

  private void accumulate(
      int opponent, int winner, double probability, double[] ev, double[] folds) {
    rank[hero] = 2 + winner;
    rank[opponent] = 2;
    for (int a = 0; a < grid.length; a++) {
      TreeState s = frames[0];
      s.copy(root);
      boolean more = s.step(grid[a]);
      if (more && grid[a] > 0 && s.due() > 0)
        folds[a] += probability * node(s, s.continuationTarget()).strategy[FOLD];
      ev[a] += probability * (more ? expect(s, 1) : s.payoff(hero, rank, root.paid[hero]));
    }
  }

  private Estimate exactLines(
      double[] ev, double[] folds, double equity, int count, int pair, Node node) {
    // The trained distribution is shared by a strength bucket. Now we have
    // exact action values against that frozen strategy for this particular
    // hand, including its blockers. Retain the mix only on competitive lines.
    double best = Arrays.stream(ev).max().orElseThrow();
    double tolerance = Coach.indifference(root.pot);
    double[] policy = node.strategy.clone();
    double mass = 0;
    for (int i = 0; i < policy.length; i++) {
      if (best - ev[i] > tolerance) policy[i] = 0;
      else mass += (policy[i] = max(policy[i], 1e-12));
    }
    List<Line> lines = new ArrayList<>();
    for (int a = 0; a < grid.length; a++) {
      policy[a] /= mass;
      lines.add(new Line(grid[a], policy[a], ev[a], 0, clamp(folds[a], 0., 1.)));
    }
    return finish(lines, clamp(equity, 0., 1.), count, pair, node, ranges.strength[pair]);
  }

  // For a fixed first action the frozen continuation can only distinguish
  // strength bins and the terminal winner. Sum the probability mass of
  // equivalent deals first, then integrate all action branches once per key.
  record Outcome(int turnRival, int riverHero, int riverRival, int winner) {}

  Estimate enumerateLate(int[] hole) {
    if (!evaluating || ranges.actors.length != 2 || root.round < 2)
      throw new IllegalStateException("Train a heads-up turn or river first.");
    int opponent = ranges.actors[0] == hero ? ranges.actors[1] : ranges.actors[0];
    int pair = Ranges.pair(hole[0], hole[1]);
    int[] runout = Arrays.copyOf(ranges.board, 5);
    int[] rivers = headsUpTurn ? Cards.remaining(hole, ranges.board) : new int[] {runout[4]};
    var groups = new LinkedHashMap<Outcome, Double>();
    var rival = ranges.seats[opponent];
    int count = 0;
    double mass = 0, share = 0;
    for (int card : rivers) {
      runout[4] = card;
      double[] table = headsUpTurn ? riverTable(card) : ranges.strength;
      int score = Cards.score(hole[0], hole[1], runout);
      long used = Ranges.bits(pair) | (1L << card);
      for (int p : rival.legal) {
        if ((Ranges.bits(p) & used) != 0) continue;
        double w = rival.weights[p];
        int compare = Integer.compare(score, Cards.score(p / 52, p % 52, runout));
        var group = new Outcome(bin(ranges.strength[p]), bin(table[pair]), bin(table[p]), compare);
        groups.merge(group, w, Double::sum);
        mass += w;
        share += w * (1 + compare) * .5;
        count++;
      }
    }
    var node = rootNode(ranges.strength[pair]);
    double[] ev = new double[grid.length], folds = new double[grid.length];
    for (var entry : groups.entrySet()) {
      Outcome k = entry.getKey();
      double probability = entry.getValue() / mass;
      strengths[2][hero] = ranges.strength[pair];
      strengths[2][opponent] = (k.turnRival + .5) / BINS;
      strengths[3][hero] = (k.riverHero + .5) / BINS;
      strengths[3][opponent] = (k.riverRival + .5) / BINS;
      accumulate(opponent, k.winner, probability, ev, folds);
    }
    return exactLines(ev, folds, share / mass, count, pair, node);
  }

  private double expect(TreeState s, int depth) {
    int raise = s.continuationTarget();
    double[] mix = node(s, raise).strategy;
    double value = 0;
    for (int a = 0; a < 3; a++)
      if (mix[a] > 0) {
        TreeState next = frames[depth];
        next.copy(s);
        boolean more = next.step(a == FOLD ? -1 : a == PASS ? 0 : raise);
        value +=
            mix[a] * (more ? expect(next, depth + 1) : next.payoff(hero, rank, root.paid[hero]));
      }
    return value;
  }

  private Hand.Seat seatFor(int i) {
    Hand.Seat s = new Hand.Seat();
    s.pos = Settings.positions(root.n)[i];
    s.profile = profiles[i];
    return s;
  }
}
