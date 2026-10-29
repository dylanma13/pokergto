import { useState, useEffect } from "react";
import { ArrowLeft, ChevronRight, RotateCcw, X, Check } from "lucide-react";
import { Hand, History, Report, Entry, pct, api, bb } from "./model";
import { Card } from "./art";
import { Feedback, Table } from "./table";

export function Summary({ history }: { history: History }) {
  const s = history.summary;
  return (
    <div className="summary">
      {[
        ["Hands", s.hands],
        ["Decisions", s.total],
        ["On strategy", s.total ? pct(s.correct / s.total) : "—"],
        ["EV lost", s.loss.toFixed(2) + " BB"],
      ].map(([k, v]) => (
        <div key={k}>
          <small>{k}</small>
          <h2>{v}</h2>
        </div>
      ))}
    </div>
  );
}

export function HistoryPage({
  history,
  replay,
  error,
}: {
  history: History;
  replay: (id: number) => void;
  error: (e: unknown) => void;
}) {
  const [rows, setRows] = useState(history.rows);
  const [more, setMore] = useState(rows.length === 100);
  const [busy, lock] = useState(false);
  const [misses, filter] = useState(false);
  const [street, choose] = useState("All streets");
  const [detail, open] = useState<{ hand: Hand; report: Report; id: number }>();
  const visible = rows.filter(
    (r) =>
      (!misses || !r.accepted) &&
      (street === "All streets" || street === r.street),
  );
  async function load() {
    lock(true);
    try {
      const older = await api<History>(
        "history?before=" + rows[rows.length - 1].id,
      );
      setRows(rows.concat(older.rows));
      setMore(older.rows.length === 100);
    } catch (e) {
      error(e);
    } finally {
      lock(false);
    }
  }
  async function review(id: number) {
    try {
      open({
        ...(await api<{ hand: Hand; report: Report }>("history/" + id)),
        id,
      });
      window.scrollTo(0, 0);
    } catch (e) {
      error(e);
    }
  }
  if (detail)
    return (
      <>
        <div className="heading">
          <button onClick={() => open(undefined)}>
            <ArrowLeft size={16} />
            History
          </button>
          <button className="primary" onClick={() => replay(detail.id)}>
            <RotateCcw size={16} />
            Replay spot
          </button>
        </div>
        <div className="playgrid">
          <div className="panel">
            <Table hand={detail.hand} />
            <div className="log">
              {detail.hand.log.map((v, i) => (
                <div key={i}>{v}</div>
              ))}
            </div>
          </div>
          <aside className="panel">
            <Feedback report={detail.report} />
          </aside>
        </div>
      </>
    );
  return (
    <>
      <div className="heading">
        <h1>Performance</h1>
        <span>All sessions</span>
      </div>
      <div className="panel">
        <Summary history={history} />
      </div>
      {!!rows.length && (
        <div className="panel trends">
          <h3>Accuracy over time</h3>
          <small>Up to 10 decisions per bar · Oldest to newest</small>
          <div className="bars">
            {Array.from({ length: Math.ceil(rows.length / 10) }, (_, k) => {
              const slice = rows
                  .slice()
                  .reverse()
                  .slice(k * 10, k * 10 + 10),
                rate = slice.filter((x) => x.accepted).length / slice.length;
              return (
                <div key={k} title={slice.length + " decisions · " + pct(rate)}>
                  <i style={{ height: pct(rate) }} />
                  <span>{Math.round(100 * rate)}%</span>
                </div>
              );
            })}
          </div>
          <div className="breakdown">
            {["Preflop", "Flop", "Turn", "River"].map((st) => {
              const r = rows.filter((x) => x.street === st);
              return (
                <div key={st}>
                  {st}{" "}
                  <b>
                    {r.length
                      ? pct(r.filter((x) => x.accepted).length / r.length)
                      : "—"}
                  </b>
                </div>
              );
            })}
          </div>
          <small>Based on {rows.length} loaded decisions</small>
        </div>
      )}
      <section className="panel list">
        <header>
          <h3>Decision history</h3>
          <div className="inline">
            <select
              aria-label="Filter street"
              value={street}
              onChange={(e) => choose(e.target.value)}
            >
              {["All streets", "Preflop", "Flop", "Turn", "River"].map((x) => (
                <option key={x}>{x}</option>
              ))}
            </select>
            <button
              className={misses ? "selected" : ""}
              onClick={() => filter(!misses)}
            >
              Mistakes only
            </button>
          </div>
        </header>
        {visible.map((r) => (
          <button className="entry" key={r.id} onClick={() => review(r.id)}>
            <div className="mini">
              {r.cards.split(" ").map((c) => (
                <Card key={c} code={c} />
              ))}
            </div>
            <div>
              <b>
                {r.pos} · {r.street}
              </b>
              <small>
                {new Date(r.time).toLocaleDateString()} · {r.depth} BB
              </small>
            </div>
            <div>
              <b>{r.choice}</b>
              <small>{pct(r.equity)} equity</small>
            </div>
            <div className={r.accepted ? "good" : "bad"}>
              {r.accepted ? <Check size={16} /> : <X size={16} />}
              <span>{r.loss.toFixed(2)} BB lost</span>
            </div>
            <ChevronRight size={16} />
          </button>
        ))}
        {!visible.length && (
          <p>
            No decisions here yet. Graded actions appear here automatically.
          </p>
        )}
        {more && (
          <button disabled={busy} onClick={load}>
            Load older decisions
          </button>
        )}
      </section>
    </>
  );
}

export function RangePage({ rows }: { rows: Entry[] }) {
  const [players, set] = useState(2),
    [values, fill] = useState<Record<string, number>>({});
  const [pick, select] = useState("AKs"),
    [error, fail] = useState(false);
  const ranks = "AKQJT98765432";
  useEffect(() => {
    let live = true;
    fill({});
    fail(false);
    api<Record<string, number>>("range/" + players)
      .then((v) => live && fill(v))
      .catch(() => live && fail(true));
    return () => {
      live = false;
    };
  }, [players]);
  const samples = rows.filter(
    (r) => r.group === pick && r.street === "Preflop",
  );
  const pairs = pick.length === 2;
  return (
    <>
      <div className="heading">
        <h1>Range explorer</h1>
        <select
          aria-label="Table size"
          value={players}
          onChange={(e) => set(+e.target.value)}
        >
          {[2, 3, 4, 5, 6, 7, 8, 9].map((n) => (
            <option key={n} value={n}>
              {n} players
            </option>
          ))}
        </select>
      </div>
      <div className="playgrid">
        <section className="panel range">
          <header>
            <h3>Preflop equity</h3>
            <small>
              Low <i className="gradient" /> High
            </small>
          </header>
          <div className="matrix">
            {Array.from(ranks, (a, i) =>
              Array.from(ranks, (b, j) => {
                const key = i === j ? a + b : i < j ? a + b + "s" : b + a + "o";
                const v = values[key],
                  intensity = Math.min(1, (v || 0) * Math.sqrt(players / 2));
                return (
                  <button
                    key={key}
                    title={v ? pct(v) : key}
                    className={key === pick ? "picked" : ""}
                    style={{
                      background:
                        "rgba(44, 214, 153," +
                        Math.max(0.05, intensity * 1.1 - 0.12) +
                        ")",
                    }}
                    onClick={() => select(key)}
                  >
                    {key}
                  </button>
                );
              }),
            )}
          </div>
          <p>
            Pairs run diagonally. Suited hands sit above the diagonal and
            offsuit hands below.
          </p>
        </section>
        <aside className="panel rangeinfo">
          <div className="overline">Selected hand</div>
          <div className="example">
            <Card code={pick[0] + "s"} />
            <Card code={pick[1] + (pick[2] === "s" ? "s" : "h")} />
          </div>
          <h2>
            {pick} · {pairs ? "Pair" : pick[2] === "s" ? "Suited" : "Offsuit"}
          </h2>
          <div className="pair">
            <span>Combinations</span>
            <b>{pairs ? 6 : pick[2] === "s" ? 4 : 12}</b>
          </div>
          <div className="pair">
            <span>Equity</span>
            <b>
              {error
                ? "Unavailable"
                : values[pick]
                  ? pct(values[pick])
                  : "Simulating…"}
            </b>
          </div>
          <p>
            Estimated share of the pot in 4,000 random showdowns against{" "}
            {players - 1} opponent{players === 2 ? "" : "s"}. This chart
            measures hand strength, not opening frequency.
          </p>
          <div className="overline">In your last 100 decisions</div>
          <p>
            {samples.length} preflop decisions with {pick}.{" "}
            {samples.length > 0 &&
              pct(samples.filter((x) => x.accepted).length / samples.length) +
                " on strategy."}
          </p>
        </aside>
      </div>
    </>
  );
}
