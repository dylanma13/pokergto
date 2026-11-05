import { useState, useEffect, useRef } from "react";
import { ArrowRight, RefreshCw } from "lucide-react";
import {
  api,
  Chart,
  Entry,
  Practice,
  positions,
  depths,
  shortStacks,
  shoveSpot,
  pct,
  defaults,
  describe,
} from "./model";
import { Card } from "./art";

type Spot = { players: number; position: string; depth: number; spot: string };
const defaultSpot: Spot = {
  players: 6,
  position: "BTN",
  depth: 100,
  spot: "Unopened",
};
const ranks = "AKQJT98765432";
const colors = ["#404047", "#916625", "#bc3136"];
const memo = new Map<string, Chart>();
const equities = new Map<number, Record<string, number>>();
const shortDefault: Spot = {
  position: "BTN",
  depth: 10,
  players: 2,
  spot: shoveSpot,
};
const keys = Array.from(ranks, (a, i) =>
  Array.from(ranks, (b, j) =>
    i === j ? a + b : i < j ? a + b + "s" : b + a + "o",
  ),
).flat();
const combos = (key: string) =>
  key.length === 2 ? 6 : key.endsWith("s") ? 4 : 12;
const cardsFor = (key: string) => [
  key[0] + "s",
  key[1] + (key[2] === "s" ? "s" : "h"),
];
export function RangePage({
  rows,
  start,
  initial = defaultSpot,
}: {
  rows: Entry[];
  initial?: Spot;
  start: Practice["start"];
}) {
  const [configuration, update] = useState(initial),
    [spot, setSpot] = useState(initial);
  const [chart, fill] = useState<Chart>(),
    [values, raw] = useState<Record<string, number>>({}),
    [matrix, mode] = useState("Strategy");
  const [pick, select] = useState("AKs"),
    [failure, fail] = useState(""),
    [retry, refresh] = useState(0);
  const samples = rows.filter(
    (r, i) => i < 100 && r.group === pick && r.street === "Preflop",
  );
  const isRaw = matrix === "Equity";
  const short = spot.spot === shoveSpot;
  const editingShort = configuration.spot === shoveSpot;
  const button = spot.position === "BTN";
  const prior = useRef(initial.spot === shoveSpot ? defaultSpot : initial);
  const shortPrior = useRef(
    initial.spot === shoveSpot ? initial : shortDefault,
  );
  const tab = isRaw ? "Equity" : editingShort ? shoveSpot : "Strategy";
  function chooseTab(name: string) {
    if (name === "Equity") {
      mode(name);
      return;
    }
    if ((name === shoveSpot) !== editingShort) {
      if (editingShort) shortPrior.current = spot;
      else prior.current = spot;
      const next = editingShort ? prior.current : shortPrior.current;
      update(next);
      setSpot(next);
    }
    mode("Strategy");
  }
  const changed = JSON.stringify(configuration) !== JSON.stringify(spot);
  useEffect(() => {
    let live = true;
    fail("");
    const key = JSON.stringify(spot);
    const known = equities.get(spot.players);
    const cached = memo.get(key);
    fill(cached);
    raw(known ?? {});
    const delay = setTimeout(() => {
      if (!known)
        api<Record<string, number>>("range/" + spot.players)
          .then((values) => {
            equities.set(spot.players, values);
            if (live) raw(values);
          })
          .catch((e) => {
            if (live && isRaw) fail(e.message);
          });
      if (!isRaw && !cached)
        api<Chart>("chart", spot)
          .then((chart) => {
            if (memo.size >= 15) memo.clear();
            memo.set(key, chart);
            if (live) fill(chart);
          })
          .catch((e) => {
            if (live) fail(e.message);
          });
    }, 120);
    return () => {
      clearTimeout(delay);
      live = false;
    };
  }, [spot, retry, isRaw]);
  const cell = chart?.cells[pick];
  const cards = cardsFor(pick);
  const overall = [0, 0, 0];
  if (chart)
    for (const k of keys) {
      const c = chart.cells[k];
      overall[0] += (c.fold * combos(k)) / 1326;
      overall[1] += (c.passive * combos(k)) / 1326;
      overall[2] += (c.raise * combos(k)) / 1326;
    }
  function render(k: string) {
    const c = chart?.cells[k];
    if (isRaw) {
      const intensity = Math.min(
        1,
        (values[k] || 0) * Math.sqrt(spot.players / 2),
      );
      return "rgba(212,56,58," + Math.max(0.05, intensity * 1.1 - 0.12) + ")";
    }
    if (!c) return "#222225";
    if (matrix === "Strategy") {
      const a = pct(c.fold),
        b = pct(c.fold + c.passive);
      return (
        "linear-gradient(90deg," +
        colors[0] +
        " " +
        a +
        "," +
        colors[1] +
        " " +
        a +
        " " +
        b +
        "," +
        colors[2] +
        " " +
        b +
        ")"
      );
    }
    const v =
      matrix === "Raise" ? c.raise : matrix === "Fold" ? c.fold : c.passive;
    return (
      "rgba(" +
      (matrix === "Raise"
        ? "230,56,63"
        : matrix === "Fold"
          ? "149,149,165"
          : "208,157,70") +
      "," +
      (0.08 + 0.8 * v) +
      ")"
    );
  }
  return (
    <div className="ranges">
      <div className="heading">
        <div>
          <h3>Preflop strategy</h3>
          <small>169 starting hands · 1,326 combinations</small>
        </div>
        <div className="segmented">
          {["Strategy", shoveSpot, "Equity"].map((name) => (
            <button
              key={name}
              className={name === tab ? "on" : ""}
              aria-pressed={name === tab}
              onClick={() => chooseTab(name)}
            >
              {name}
            </button>
          ))}
        </div>
      </div>
      {isRaw ? (
        <label className="equityfield">
          Table size
          <select
            aria-label="Equity table size"
            value={spot.players}
            onChange={(e) => {
              const n = Number(e.target.value);
              const next = { ...defaultSpot, players: n };
              update(next);
              setSpot(next);
            }}
          >
            {[2, 3, 4, 5, 6, 7, 8, 9].map((n) => (
              <option key={n} value={n}>
                {n} players
              </option>
            ))}
          </select>
        </label>
      ) : (
        <form
          className={
            "panel rangecontrols" + (editingShort ? " shortstack" : "")
          }
          onSubmit={(e) => {
            e.preventDefault();
            if (editingShort && !isRaw) mode("Strategy");
            setSpot(configuration);
          }}
        >
          {!editingShort && (
            <label>
              Table
              <select
                aria-label="Table size"
                value={configuration.players}
                onChange={(e) =>
                  update({
                    ...configuration,
                    players: +e.target.value,
                    position: positions(+e.target.value).includes(
                      configuration.position,
                    )
                      ? configuration.position
                      : "BTN",
                  })
                }
              >
                {[2, 3, 4, 5, 6, 7, 8, 9].map((n) => (
                  <option key={n} value={n}>
                    {n} players
                  </option>
                ))}
              </select>
            </label>
          )}
          <label>
            Position
            <select
              aria-label="Chart position"
              value={configuration.position}
              onChange={(e) =>
                update({ ...configuration, position: e.target.value })
              }
            >
              {positions(configuration.players)
                .slice(1)
                .map((p) => (
                  <option key={p}>{p}</option>
                ))}
            </select>
          </label>
          <label>
            Stack
            <select
              aria-label="Chart depth"
              value={configuration.depth}
              onChange={(e) =>
                update({ ...configuration, depth: +e.target.value })
              }
            >
              {(editingShort ? shortStacks : depths).map((d) => (
                <option key={d} value={d}>
                  {d} BB
                </option>
              ))}
            </select>
          </label>
          {!editingShort && (
            <label>
              Action
              <select
                aria-label="Chart spot"
                value={configuration.spot}
                onChange={(e) =>
                  update({ ...configuration, spot: e.target.value })
                }
              >
                {["Unopened", "Facing bet", "3-bet", "4-bet"].map((p) => (
                  <option key={p}>{p}</option>
                ))}
              </select>
            </label>
          )}
          <button className="primary" disabled={!changed}>
            <RefreshCw size={16} />
            Update range
          </button>
        </form>
      )}
      <div className="playgrid">
        <section className="panel range">
          <header>
            <h3>
              {isRaw
                ? "Raw equity"
                : spot.position + " · " + spot.depth + " BB · " + spot.spot}
            </h3>
            {isRaw ? (
              <small>
                Low <i className="gradient" /> High
              </small>
            ) : (
              <select
                aria-label="Frequency filter"
                value={matrix}
                onChange={(e) => mode(e.target.value)}
              >
                <option value="Strategy">All actions</option>
                {(!short || button) && (
                  <option value="Raise">{short ? "Shove" : "Raise"}</option>
                )}
                {(!short || !button) && (
                  <option value="Call / check">
                    {short ? "Call" : "Call / check"}
                  </option>
                )}
                <option>Fold</option>
              </select>
            )}
          </header>
          {!isRaw && (
            <div className="legend">
              {[
                "Fold",
                chart?.call ? "Call" : "Check",
                short ? "Shove" : "Raise",
              ].map(
                (k, i) =>
                  (!short || i !== (button ? 1 : 2)) && (
                    <span key={i}>
                      <i style={{ background: colors[i] }} />
                      {k} <b>{chart ? pct(overall[i]) : "—"}</b>
                    </span>
                  ),
              )}
            </div>
          )}
          <div className="matrixwrap">
            <div className="matrix">
              {keys.map((k) => {
                const c = chart?.cells[k];
                return (
                  <button
                    key={k}
                    className={k === pick ? "picked" : ""}
                    aria-pressed={k === pick}
                    onClick={() => select(k)}
                    title={
                      isRaw
                        ? values[k]
                          ? pct(values[k])
                          : k
                        : c
                          ? "Fold " +
                            pct(c.fold) +
                            " · Passive " +
                            pct(c.passive) +
                            " · Raise " +
                            pct(c.raise)
                          : k
                    }
                    style={{ background: render(k) }}
                  >
                    {k}
                  </button>
                );
              })}
            </div>
            {(isRaw ? !values[pick] : !chart) && (
              <div className="solving">
                {failure ? (
                  <div>
                    <p role="alert">{failure}</p>
                    <button onClick={() => refresh(retry + 1)}>
                      Retry solve
                    </button>
                  </div>
                ) : (
                  <>
                    <RefreshCw className="spin" size={18} />
                    Solving 169 hands…
                  </>
                )}
              </div>
            )}
          </div>
          <p>
            Suited hands are above the diagonal, offsuit below.{" "}
            {isRaw
              ? spot.players === 2
                ? "Exact equity against a random hand."
                : "Estimated equity against random hands. Position, stack and prior bets do not change raw equity."
              : "The width of each color shows its estimated frequency. Totals weight each class by its number of combinations."}
          </p>
        </section>
        <aside className="panel rangeinfo">
          <div className="overline">Selected hand</div>
          <div className="handtitle">
            <div className="example">
              <Card code={cards[0]} />
              <Card code={cards[1]} />
            </div>
            <div>
              <h2>{pick}</h2>
              <small>{combos(pick)} combinations</small>
            </div>
          </div>
          <div className="pair">
            <span>Random field · {spot.players} seats</span>
            <b>{values[pick] ? pct(values[pick]) : "—"}</b>
          </div>
          {!isRaw && cell && chart && (
            <>
              <div className="pair">
                <span>
                  {short
                    ? button
                      ? "Equity if called"
                      : "Equity vs shove"
                    : "Modeled · " + chart.live + " live"}
                </span>
                <b>{pct(cell.equity)}</b>
              </div>
              <div className="linebreak" />
              <div className="overline">Action mix</div>
              {cell.options.map((o) => (
                <div className="frequency" key={describe(o)}>
                  <div className="pair">
                    <b>{describe(o)}</b>
                    <small>{o.ev.toFixed(2)} BB</small>
                    <strong>{pct(o.frequency)}</strong>
                  </div>
                  <div className="track">
                    <i
                      style={{
                        width: pct(o.frequency),
                        background:
                          colors[o.action === "Fold" ? 0 : o.total ? 2 : 1],
                      }}
                    />
                  </div>
                </div>
              ))}
              {short ? (
                <p>
                  Only all-in and fold on the button, call and fold in the big
                  blind. Equal stacks, no ante or rake. Best-response gap across
                  both seats: {chart.gap?.toFixed(6)} BB.
                </p>
              ) : (
                <p>
                  {chart.iterations.toLocaleString()} training traversals ·{" "}
                  {chart.rollouts} sampled runouts per hand class. The trainer
                  runs a larger evaluation, so close decisions may differ.
                </p>
              )}
            </>
          )}
          {!isRaw && (
            <button
              disabled={changed}
              className="primary full"
              onClick={() =>
                start({
                  ...defaults,
                  ...spot,
                  mode: "Drill",
                  profile: "GTO",
                  opponentDepth: spot.depth,
                  street: "Preflop",
                  hole: cards.join(" "),
                })
              }
            >
              Practice {pick} <ArrowRight size={16} />
            </button>
          )}
          {!isRaw && short && (
            <button
              disabled={changed}
              className="full"
              onClick={() =>
                start(
                  {
                    ...defaults,
                    ...spot,
                    mode: "Drill",
                    profile: "GTO",
                    opponentDepth: spot.depth,
                    street: "Preflop",
                  },
                  10,
                )
              }
            >
              Practice 10 random hands
            </button>
          )}
          <p>
            {samples.length
              ? samples.length +
                " preflop decisions with " +
                pick +
                " in your last 100 moves. " +
                pct(samples.filter((s) => s.accepted).length / samples.length) +
                " accepted."
              : "No recent preflop decisions with " + pick + "."}
          </p>
        </aside>
      </div>
    </div>
  );
}
