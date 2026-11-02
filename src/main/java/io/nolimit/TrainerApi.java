package io.nolimit;

import static io.nolimit.Settings.STREETS;

import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class TrainerApi {
  private final ReplayCodec codec;
  private final TableStudies studies = new TableStudies();
  private final SecureRandom random = new SecureRandom();
  private final Map<Integer, Map<String, Double>> ranges = new ConcurrentHashMap<>();

  TrainerApi(ReplayCodec codec) {
    this.codec = codec;
  }

  @ExceptionHandler(IllegalArgumentException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, String> invalid(IllegalArgumentException ex) {
    return Map.of("message", Objects.toString(ex.getMessage(), "Invalid decision."));
  }

  @ExceptionHandler(ReplayCodec.Expired.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  public Map<String, String> expired() {
    return Map.of(
        "message",
        "This hand belongs to a different installation. Deal a new spot. Your previous grades are"
            + " still available.");
  }

  record VisibleSeat(
      String pos,
      String profile,
      int stack,
      int street,
      String label,
      boolean folded,
      List<String> cards) {}

  record View(
      String id,
      int step,
      Settings settings,
      List<VisibleSeat> seats,
      int hero,
      String street,
      List<String> board,
      int pot,
      int call,
      int min,
      int max,
      boolean canRaise,
      String raiseName,
      boolean done,
      String result,
      List<String> log,
      String strength,
      String draw,
      String drawDetail,
      int live,
      int raises,
      int contestable,
      int effective) {}

  private View view(Hand h) {
    if (h == null) return null;
    List<VisibleSeat> seats = new ArrayList<>();
    var hero = h.seats[h.hero];
    for (var s : h.seats) {
      var cards = s == hero || (h.showdown && !s.folded) ? Cards.names(s.cards) : List.<String>of();
      seats.add(new VisibleSeat(s.pos, s.profile, s.stack, s.street, s.label, s.folded, cards));
    }
    var draws = HandReading.draws(hero.cards[0], hero.cards[1], h.board());
    return new View(
        h.id,
        h.step,
        h.settings,
        seats,
        h.hero,
        STREETS[h.round],
        Cards.names(h.board()),
        h.pot(),
        h.owed(hero),
        hero.street + h.minCost(hero),
        hero.street + hero.stack,
        !h.done && h.canRaise(hero),
        h.price == 0 ? "Bet" : "Raise",
        h.done,
        h.result,
        h.log,
        HandReading.made(hero.cards, h.board()),
        draws.label(),
        draws.detail(),
        h.live(),
        h.raises,
        h.contestable(hero),
        Math.max(0, h.cap(hero)));
  }

  static final class Progress {
    public TableReads reads = new TableReads();
    public PlayerModel model = new PlayerModel();
    public DealMixer.Rotation rotation = new DealMixer.Rotation();
    public long checks;
  }

  record State(
      View hand,
      String token,
      String progress,
      Insights.Learning learning,
      Coach.Report report,
      Insights.Context context,
      String group) {}

  record Deal(Settings settings, String progress) {}

  record Move(String token, String progress, String id, int step, String action, int total) {}

  record Replay(String token, String progress, boolean single) {}

  private State state(Hand h, Progress p, Coach.Report report, Insights.Context context) {
    var m = p.model;
    long n = Math.max(1, m.observations);
    var learning =
        new Insights.Learning(
            m.observations,
            m.correct,
            m.logLoss / n,
            m.baselineLoss / n,
            m.confidence(),
            m.counts,
            p.reads.summary());
    return new State(
        view(h),
        codec.seal(h),
        codec.seal(p),
        learning,
        report,
        context,
        Cards.group(h.seats[h.hero].cards));
  }

  @PostMapping("/validate")
  public Settings validate(@RequestBody Settings s) {
    s.validate();
    return s;
  }

  @PostMapping("/deal")
  public State deal(@RequestBody Deal d) {
    if (d.settings == null) throw new IllegalArgumentException("Choose a table setup.");
    Progress p = new Progress();
    if (d.progress != null) {
      try {
        p = codec.open(d.progress, Progress.class);
      } catch (ReplayCodec.Expired replacedKey) {
        /* New installation. History remains in the browser. */
      }
    }
    var m = p.model;
    Hand h =
        new DealMixer(p.rotation, random.nextLong())
            .deal(
                d.settings,
                m,
                (m.counts[2] + 3.) / (10 + m.observations),
                (m.counts[0] + 3.) / (10 + m.observations - p.checks),
                p.reads);
    return state(h, p, null, null);
  }

  private Hand decision(Move move) {
    Hand h = codec.open(move.token, Hand.class);
    if (h.done
        || !h.id.equals(move.id)
        || h.step != move.step
        || h.turn != h.hero
        || move.action == null)
      throw new IllegalArgumentException("This decision has changed. Refresh to resume.");
    return h;
  }

  @PostMapping("/act")
  public State act(@RequestBody Move move) {
    Hand h = decision(move);
    Progress p = codec.open(move.progress, Progress.class);
    h.model = p.model;
    h.reads = p.reads;
    var report = Coach.grade(h, move.action, move.total);
    var context = Insights.Context.capture(h, report);
    if (!h.replay && !h.settings.pushFold()) {
      p.reads.observe(h, move.action, move.total);
      h.model.observe(h, move.action);
      if ("Check".equals(move.action)) p.checks++;
    }
    // Use updated, smoothed behavior immediately for the rest of the hand.
    h.aggression = (p.model.counts[2] + 3.) / (10 + p.model.observations);
    h.foldRate = (p.model.counts[0] + 3.) / (10 + p.model.observations - p.checks);
    h.act(move.action, move.total);
    if (h.settings.mode().equals("Hand")) h.advance();
    else {
      h.done = true;
      h.result = "Drill complete";
    }
    return state(h, p, report, context.finished(h.showdown));
  }

  @PostMapping("/replay")
  public State replay(@RequestBody Replay r) {
    Hand h = codec.open(r.token, Hand.class);
    if (h.done) throw new IllegalArgumentException("Pick an earlier decision.");
    h.id = UUID.randomUUID().toString();
    h.replay = true;
    if (r.single) {
      h.fromHand |= h.settings.mode().equals("Hand");
      h.settings = h.settings.single();
    }
    return state(h, codec.open(r.progress, Progress.class), null, null);
  }

  @PostMapping("/analyze")
  public Coach.Report analyze(@RequestBody Move move) {
    Hand h = decision(move);
    h.settings = h.settings.deeper();
    return Coach.grade(h, move.action, move.total);
  }

  record Comparison(Move move, String opponent) {}

  @PostMapping("/compare")
  public Coach.Report compare(@RequestBody Comparison request) {
    if (request.move == null
        || request.opponent == null
        || !Settings.PROFILES.contains(request.opponent))
      throw new IllegalArgumentException("Select a supported opponent style.");
    Hand h = decision(request.move);
    if (h.settings.pushFold())
      throw new IllegalArgumentException("The shove-or-fold game uses equilibrium ranges.");
    h.settings = h.settings.review(!request.opponent.equals("GTO"), false);
    for (int i = 0; i < h.seats.length; i++) if (i != h.hero) h.seats[i].profile = request.opponent;
    return Coach.grade(h, request.move.action, request.move.total);
  }

  @PostMapping("/matchup")
  public Matchup matchup(@RequestBody Comparison request) {
    if (request.move == null) throw new IllegalArgumentException("Select a decision.");
    var h = decision(request.move);
    return Matchup.evaluate(h.seats[h.hero].cards, h.board(), request.opponent);
  }

  record Source(String text) {}

  record ImportedDecision(
      View hand,
      String token,
      String action,
      int total,
      Coach.Report report,
      Insights.Context context,
      String group) {}

  record Imported(String id, double depth, List<ImportedDecision> decisions) {}

  @PostMapping("/import")
  public Imported importHand(@RequestBody Source source) {
    var parsed = new HandImporter(codec, random.nextLong()).parse(source.text);
    List<ImportedDecision> decisions = new ArrayList<>();
    double depth = 0;
    for (var spot : parsed.decisions()) {
      Hand h = codec.open(spot.token(), Hand.class);
      var hero = h.seats[h.hero];
      depth = hero.initial / 10.;
      var grade = Coach.grade(h, spot.action(), spot.total());
      var context = Insights.Context.capture(h, grade).finished(parsed.showdown());
      decisions.add(
          new ImportedDecision(
              view(h),
              spot.token(),
              spot.action(),
              spot.total(),
              grade,
              context,
              Cards.group(hero.cards)));
    }
    return new Imported(parsed.id(), depth, decisions);
  }

  @PostMapping("/chart")
  public TableStudies.Chart chart(@RequestBody TableStudies.Spot spot) {
    return studies.chart(spot);
  }

  @GetMapping("/range/{players}")
  public Object range(@PathVariable int players) {
    if (players < 2 || players > 9) throw new IllegalArgumentException("Select 2 to 9 players.");
    return ranges.computeIfAbsent(
        players,
        n -> {
          Map<String, Double> values = new LinkedHashMap<>();
          var hands = new ArrayList<>(Ranges.representatives().entrySet());
          double[] results = new double[hands.size()];
          SolverPool.each(
              hands.size(),
              i -> {
                var hole = hands.get(i).getValue();
                results[i] =
                    n == 2
                        ? PreflopEquity.random[Ranges.pair(hole[0], hole[1])]
                        : Cards.equity(hole, new int[0], n - 1, 4000);
              });
          for (int i = 0; i < hands.size(); i++) values.put(hands.get(i).getKey(), results[i]);
          return values;
        });
  }
}
