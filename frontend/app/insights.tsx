import { Trend } from "./trend";
import { useEffect, useState } from "react";
import {
  ArrowRight,
  BrainCircuit,
  Clock,
  Download,
  Goal,
  History,
  Target,
  Zap,
} from "lucide-react";
import { Importer } from "./importer";
import { insights } from "./summarize";
import { exportCsv } from "./library";
import { pct, Insights, Practice, defaults } from "./model";

export function Dashboard({
  start,
  replay,
  imported,
  review,
}: Practice & { imported: () => void; review: (ids: number[]) => void }) {
  const [days, setDays] = useState(0),
    [error, setError] = useState(false),
    [data, fill] = useState<Insights>(),
    [dimension, choose] = useState("Street");
  const [retry, refresh] = useState(0);
  useEffect(() => {
    let live = true;
    fill(undefined);
    setError(false);
    choose("Street");
    insights(days)
      .then((r) => live && fill(r))
      .catch(() => live && setError(true));
    return () => {
      live = false;
    };
  }, [days, retry]);
  const slices = data?.groups?.[dimension] || [];
  const model = data?.learning;
  return (
    <div className="insights">
      <div className="heading">
        <div>
          <h1>Review</h1>
          <small>Saved in this browser · Local time</small>
        </div>
        <div className="inline">
          <Importer
            refresh={() => {
              refresh((n) => n + 1);
              imported();
            }}
          />
          <select
            aria-label="Time period"
            value={days}
            onChange={(e) => setDays(+e.target.value)}
          >
            <option value="0">All time</option>
            {[7, 30, 90].map((x) => (
              <option key={x} value={x}>
                Last {x} days
              </option>
            ))}
          </select>
          <button
            onClick={() => exportCsv().catch(() => setError(true))}
            className="download"
            aria-label="Export decisions as CSV"
            title="Download all decisions"
          >
            <Download size={17} />
          </button>
        </div>
      </div>
      {error ? (
        <button onClick={() => refresh(retry + 1)}>Retry</button>
      ) : !data ? (
        <p>Building your report…</p>
      ) : data.count === 0 ? (
        <section className="panel emptyview">
          <Target size={36} />
          <h2>Start with one decision</h2>
          <p>
            After a few hands you’ll see where your decisions cost the most and
            which spots to practice next.
          </p>
          <button
            className="primary"
            onClick={() =>
              start({ ...defaults, mode: "Drill", position: "Random" }, 5)
            }
          >
            Start five spots <ArrowRight size={16} />
          </button>
        </section>
      ) : (
        <>
          <div className="kpis">
            {[
              [
                "Decisions",
                data.count,
                data.hands + (data.hands === 1 ? " hand" : " hands"),
              ],
              [
                "On strategy",
                pct(data.hits / data.count),
                data.hits + " accepted",
              ],
              [
                "Loss per move",
                (data.loss / data.count).toFixed(2) + " BB",
                data.loss.toFixed(2) + " BB total",
              ],
              [
                "Day streak",
                data.streak,
                data.today +
                  (data.today === 1 ? " decision today" : " decisions today"),
              ],
            ].map(([k, v, s]) => (
              <div className="panel" key={k}>
                <small>{k}</small>
                <h2>{v}</h2>
                <p>{s}</p>
              </div>
            ))}
          </div>
          {data.queue.count > 0 && (
            <div className="due">
              <div>
                <b>
                  {data.queue.count}{" "}
                  {data.queue.count === 1
                    ? "missed decision"
                    : "missed decisions"}{" "}
                  due
                </b>
                <small>
                  Correct retries come back in 1, 3, 7, 14, then 30 days. Misses
                  return in 10 minutes.
                </small>
              </div>
              <button onClick={() => review(data.queue.ids)}>
                Review {data.queue.ids.length} now <ArrowRight size={16} />
              </button>
            </div>
          )}
          {!data.queue.count && data.queue.next && (
            <p className="nextreview">
              Next retry due{" "}
              {new Date(data.queue.next).toLocaleString([], {
                dateStyle: "medium",
                timeStyle: "short",
              })}
              .
            </p>
          )}
          {data.leaks.length > 0 && (
            <div className="focusrow">
              <div>
                <small>Suggested practice</small>
                <b>
                  {data.leaks[0].drill.position} · {data.leaks[0].drill.street}{" "}
                  · {data.leaks[0].drill.depth} BB
                </b>
                <span>
                  {data.leaks[0].focus}
                  {data.leaks[0].tentative ? " (early signal)" : ""}
                </span>
              </div>
              <button
                className="primary"
                onClick={() => start(data.leaks[0].drill, 5)}
              >
                Train 5 spots <ArrowRight size={16} />
              </button>
            </div>
          )}
          <details className="analytics">
            <summary>Detailed stats &amp; practice plan</summary>
            <div className="insightgrid">
              <div className="column">
                <Trend points={data.trend} />
                <section className="panel split">
                  <header>
                    <h3>Results by category</h3>
                    <select
                      aria-label="Breakdown"
                      value={dimension}
                      onChange={(e) => choose(e.target.value)}
                    >
                      {Object.keys(data.groups).map((x) => (
                        <option key={x}>{x}</option>
                      ))}
                    </select>
                  </header>
                  <div className="slice headrow">
                    <small>{dimension}</small>
                    <small>Moves</small>
                    <small>Accuracy</small>
                    <small>BB / move</small>
                  </div>
                  {slices.map((s) => (
                    <div className="slice" key={s.name}>
                      <b>{s.name}</b>
                      <span>{s.count}</span>
                      <div>
                        {pct(s.hits / s.count)}
                        <div className="track">
                          <i style={{ width: pct(s.hits / s.count) }} />
                        </div>
                      </div>
                      <span>{s.average.toFixed(2)}</span>
                    </div>
                  ))}
                  <p>
                    Includes all model grades, with {data.uncertain} close
                    decisions. Mixed tables use the last active aggressor when
                    known.
                  </p>
                </section>
                <section className="panel sessions">
                  <header>
                    <h3>
                      <Clock size={18} />
                      Sessions
                    </h3>
                    <small>30 minutes apart</small>
                  </header>
                  {data.sessions.map((s) => (
                    <div className="sessionrow" key={s.start}>
                      <div>
                        <b>{new Date(s.start).toLocaleDateString()}</b>
                        <small>
                          {new Date(s.start).toLocaleTimeString([], {
                            hour: "2-digit",
                            minute: "2-digit",
                          })}{" "}
                          · {Math.max(1, Math.ceil((s.end - s.start) / 60000))}{" "}
                          min
                        </small>
                      </div>
                      <span>{s.count} moves</span>
                      <span>{pct(s.hits / s.count)}</span>
                      <span>{s.loss.toFixed(2)} BB lost</span>
                    </div>
                  ))}
                </section>
              </div>
              <div className="column">
                <section className="panel plans">
                  <header>
                    <h3>
                      <Goal size={19} />
                      Practice plan
                    </h3>
                    <small>Based on misses</small>
                  </header>
                  {data.leaks.length === 0 ? (
                    <div className="plan">
                      <h3>No clear leaks yet</h3>
                      <p>
                        Mix up the cards and positions to test your decisions
                        under different conditions.
                      </p>
                      <button
                        className="primary"
                        onClick={() =>
                          start(
                            { ...defaults, mode: "Drill", position: "Random" },
                            5,
                          )
                        }
                      >
                        Start five spots <ArrowRight size={16} />
                      </button>
                    </div>
                  ) : (
                    data.leaks.map((l, i) => (
                      <div className="plan" key={l.decision}>
                        <div className="planlabel">
                          <span>
                            0{i + 1} / {l.area}
                          </span>
                          <small>
                            {l.tentative ? "Early signal" : "Recurring leak"}
                          </small>
                        </div>
                        <h3>
                          {l.name} · {l.focus}
                        </h3>
                        <p>
                          {l.misses} clear {l.misses === 1 ? "miss" : "misses"}{" "}
                          in {l.count}{" "}
                          {l.count === 1 ? "decision" : "decisions"}. Practice{" "}
                          {l.drill.position} on the{" "}
                          {l.drill.street.toLowerCase()} at {l.drill.depth} BB.
                        </p>
                        <div className="inline">
                          <button
                            className={i === 0 ? "primary" : ""}
                            onClick={() => start(l.drill, 5)}
                          >
                            <Zap size={15} />
                            Train 5 spots
                          </button>
                          <button
                            className="quiet"
                            onClick={() => replay(l.decision)}
                          >
                            <History size={14} />
                            Replay
                          </button>
                        </div>
                      </div>
                    ))
                  )}
                  <p className="note">
                    Ranked by repeated misses and their estimated cost. Close
                    calls are excluded. Fewer than eight observations or three
                    misses count as an early signal.
                  </p>
                </section>
                <section className="panel tendencies">
                  <header>
                    <h3>Playing style</h3>
                    <small>Full hands</small>
                  </header>
                  {data.metrics.map((m) => (
                    <div className="metricrow" key={m.name}>
                      <span>{m.name}</span>
                      <small>
                        {m.made} / {m.attempts}
                      </small>
                      <b>{m.attempts ? pct(m.made / m.attempts) : "—"}</b>
                    </div>
                  ))}
                  <details>
                    <summary>How these stats work</summary>
                    <p>
                      VPIP counts hands where you voluntarily put chips in
                      preflop. PFR counts hands where you raised preflop. A
                      3-bet is a re-raise of an opener. A flop continuation bet
                      follows your last preflop raise. Aggression measures
                      postflop bets and raises per decision. Replays and drills
                      are excluded.
                    </p>
                  </details>
                </section>
                {model && (
                  <section className="panel learning">
                    <header>
                      <h3>
                        <BrainCircuit size={18} />
                        How bots read you
                      </h3>
                    </header>
                    <p>All time · {model.moves} original decisions</p>
                    <div className="modelmix">
                      {model.counts.map((n, i) => (
                        <i
                          key={i}
                          style={{ width: pct(n / Math.max(1, model.moves)) }}
                        />
                      ))}
                    </div>
                    <div className="mixkey">
                      <span>Fold {model.counts[0]}</span>
                      <span>Passive {model.counts[1]}</span>
                      <span>Aggressive {model.counts[2]}</span>
                    </div>
                    <div className="pair">
                      <span>Prediction accuracy</span>
                      <b>
                        {model.moves ? pct(model.correct / model.moves) : "—"}
                      </b>
                    </div>
                    <div className="pair">
                      <span>Log loss · lower is better</span>
                      <b>{model.moves ? model.logLoss.toFixed(3) : "—"}</b>
                    </div>
                    <div className="pair">
                      <span>Uniform baseline</span>
                      <b>{model.moves ? model.baseline.toFixed(3) : "—"}</b>
                    </div>
                    <p>
                      Opponents compare your overall fold rate with predictions
                      from your betting history, the street and the price you
                      face. More accurate predictions get more weight. The GTO
                      bot stays independent.
                    </p>
                    {!!model.reads?.length && (
                      <>
                        <h4>Recent folds by price</h4>
                        {model.reads.map((r) => (
                          <div
                            key={r.street + r.price}
                            className="pair readrow"
                          >
                            <span>
                              {r.street} · {r.price}
                              <small>
                                {r.folded} folds in {r.faced} decisions
                              </small>
                            </span>
                            <b>{pct(r.recentFold)}</b>
                          </div>
                        ))}
                        <p>
                          Price means the equity needed to call. Percentages
                          give recent hands more weight. Each row needs five
                          decisions.
                        </p>
                      </>
                    )}
                    <small>
                      Replays, imports and shove-or-fold drills stay out of
                      opponent learning.
                    </small>
                  </section>
                )}
              </div>
            </div>
          </details>
        </>
      )}
    </div>
  );
}
