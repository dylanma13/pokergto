package io.riverlab;

import static io.riverlab.Settings.STREETS;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class TrainerApi {
  private final JdbcTemplate db;
  private final BCryptPasswordEncoder passwords;
  private final ObjectMapper json;
  private final SecureRandom random = new SecureRandom();
  private final Map<Integer, Map<String, Double>> ranges = new ConcurrentHashMap<>();

  TrainerApi(JdbcTemplate db, BCryptPasswordEncoder passwords, ObjectMapper json) {
    this.db = db;
    this.passwords = passwords;
    this.json = json;
  }

  @ExceptionHandler(IllegalArgumentException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, String> invalid(IllegalArgumentException ex) {
    return Map.of("message", ex.getMessage());
  }

  @GetMapping("/session")
  public Object session(Principal user, CsrfToken token) {
    return Map.of("user", user == null ? "" : user.getName(), "csrf", token.getToken());
  }

  record Credentials(String username, String password) {}

  @PostMapping("/register")
  public Object register(@RequestBody Credentials c) {
    if (c.username == null || !c.username.matches("[a-z0-9_]{3,24}"))
      throw new IllegalArgumentException("Use 3–24 letters, numbers or underscores.");
    if (c.password == null
        || c.password.length() < 8
        || c.password.getBytes(StandardCharsets.UTF_8).length > 72)
      throw new IllegalArgumentException("Use at least 8 characters and at most 72 bytes.");
    try {
      db.update(
          "insert into players(username,password_hash) values (?,?)",
          c.username,
          passwords.encode(c.password));
    } catch (DuplicateKeyException e) {
      throw new IllegalArgumentException("That name is already taken.");
    }
    return Map.of("created", true);
  }

  private String encode(Object value) {
    try {
      return json.writeValueAsString(value);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }

  private <T> T decode(String value, Class<T> type) {
    try {
      return value == null ? null : json.readValue(value, type);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }

  private Hand current(Principal user, boolean lock) {
    return decode(
        db.queryForObject(
            "select active_hand from players where username=?" + (lock ? " for update" : ""),
            String.class,
            user.getName()),
        Hand.class);
  }

  private void save(Principal user, Hand h) {
    db.update("update players set active_hand=? where username=?", encode(h), user.getName());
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
      String strength) {}

  private View view(Hand h) {
    if (h == null) return null;
    List<VisibleSeat> seats = new ArrayList<>();
    var hero = h.seats[h.hero];
    for (var s : h.seats) {
      var cards = s == hero || (h.showdown && !s.folded) ? Cards.names(s.cards) : List.<String>of();
      seats.add(new VisibleSeat(s.pos, s.profile, s.stack, s.street, s.label, s.folded, cards));
    }
    String strength =
        h.round == 0
            ? Cards.group(hero.cards)
            : Cards.CLASSES[Cards.score(hero.cards[0], hero.cards[1], h.board()) >>> 20];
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
        strength);
  }

  @GetMapping("/hand")
  public Object hand(Principal user) {
    return Collections.singletonMap("hand", view(current(user, false)));
  }

  @PostMapping("/deal")
  @Transactional
  public View deal(Principal user, @RequestBody Settings config) {
    current(user, true);
    if (config.mode() == null
        || config.street() == null
        || config.position() == null
        || config.profile() == null
        || config.spot() == null)
      throw new IllegalArgumentException("Complete the table settings.");
    double[] stats =
        db.queryForObject(
            """
select count(*), count(case when move_name in ('Raise','Bet') then 1 end),
count(case when move_name='Fold' then 1 end), count(case when move_name='Check' then 1 end)
from decisions where username=?
""",
            (r, i) ->
                new double[] {
                  (r.getLong(2) + 3.0) / (10 + r.getLong(1)),
                  (r.getLong(3) + 3.0) / (10 + r.getLong(1) - r.getLong(4))
                },
            user.getName());
    Hand h = new Hand(config, random.nextLong(), stats[0], stats[1]);
    save(user, h);
    return view(h);
  }

  record Move(String id, int step, String action, int total) {}

  @PostMapping("/act")
  @Transactional
  public Object act(Principal user, @RequestBody Move move) {
    Hand h = current(user, true);
    if (h == null || !h.id.equals(move.id) || h.step != move.step || h.done)
      throw new IllegalArgumentException("This decision has changed. Refresh to resume.");
    var hero = h.seats[h.hero];
    int street = h.round;
    String snapshot = encode(h);
    var report = Coach.grade(h, move.action, move.total);
    h.act(move.action, move.total);
    if (h.settings.mode().equals("Hand")) h.advance();
    else {
      h.done = true;
      h.result = "Drill complete";
    }
    db.update(
        """
insert into decisions(username,played_at,hand_id,street,position_name,depth,cards,hand_class,
move_name,choice,accepted,loss,equity,snapshot,feedback) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
""",
        user.getName(),
        System.currentTimeMillis(),
        h.id,
        STREETS[street],
        hero.pos,
        h.settings.depth(),
        String.join(" ", Cards.names(hero.cards)),
        Cards.group(hero.cards),
        move.action,
        report.chosen(),
        report.accepted(),
        report.loss(),
        report.equity(),
        snapshot,
        encode(report));
    save(user, h);
    return Map.of("hand", view(h), "report", report);
  }

  @GetMapping("/history")
  public Object history(Principal user, @RequestParam(defaultValue = "0") long before) {
    var rows =
        db.query(
            """
select id,played_at,street,position_name,depth,cards,hand_class,choice,accepted,loss,equity,hand_id
from decisions where username=? and id<? order by id desc limit 100
""",
            (r, i) ->
                new Entry(
                    r.getLong(1),
                    r.getLong(2),
                    r.getString(3),
                    r.getString(4),
                    r.getInt(5),
                    r.getString(6),
                    r.getString(7),
                    r.getString(8),
                    r.getBoolean(9),
                    r.getDouble(10),
                    r.getDouble(11),
                    r.getString(12)),
            user.getName(),
            before > 0 ? before : Long.MAX_VALUE);
    var summary =
        db.queryForObject(
            """
            select count(*),count(distinct hand_id),count(case when accepted then 1 end),sum(loss)
            from decisions where username=?
            """,
            (r, i) ->
                Map.of(
                    "total",
                    r.getLong(1),
                    "hands",
                    r.getLong(2),
                    "correct",
                    r.getLong(3),
                    "loss",
                    r.getDouble(4)),
            user.getName());
    return Map.of("rows", rows, "summary", summary);
  }

  record Entry(
      long id,
      long time,
      String street,
      String pos,
      int depth,
      String cards,
      String group,
      String choice,
      boolean accepted,
      double loss,
      double equity,
      String handId) {}

  private String saved(Principal user, long id, String column) {
    return db
        .query(
            "select " + column + " from decisions where id=? and username=?",
            (rs, i) -> rs.getString(1),
            id,
            user.getName())
        .stream()
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Decision unavailable."));
  }

  @GetMapping("/history/{id}")
  public Object review(Principal user, @PathVariable long id) {
    return Map.of(
        "hand",
        view(decode(saved(user, id, "snapshot"), Hand.class)),
        "report",
        decode(saved(user, id, "feedback"), Coach.Report.class));
  }

  @PostMapping("/replay/{id}")
  @Transactional
  public View replay(Principal user, @PathVariable long id) {
    current(user, true);
    Hand h = decode(saved(user, id, "snapshot"), Hand.class);
    h.id = UUID.randomUUID().toString();
    save(user, h);
    return view(h);
  }

  @GetMapping("/range/{players}")
  public Object range(@PathVariable int players) {
    if (players < 2 || players > 9) throw new IllegalArgumentException("Select 2 to 9 players.");
    return ranges.computeIfAbsent(
        players,
        n -> {
          Map<String, Double> values = new LinkedHashMap<>();
          for (int row = 12; row >= 0; row--)
            for (int col = 12; col >= 0; col--) {
              int[] cards = {4 * row, 4 * col + (row > col ? 0 : 1)};
              values.put(Cards.group(cards), Cards.equity(cards, new int[0], n - 1, 4000));
            }
          return values;
        });
  }
}
