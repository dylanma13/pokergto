import { useState } from "react";
import { Check, Crosshair, Info } from "lucide-react";
import { Report, pct, describe, shoveSpot } from "./model";
import { SolverDetails } from "./solver-details";
export function Feedback({ report: r }: { report: Report }) {
  const [details, setDetails] = useState(false);
  const a = r.analysis;
  const signed = (ev: number) =>
    (ev >= 0.005 ? "+" : "") +
    (Math.abs(ev) < 0.005 ? "0.00" : ev.toFixed(2)) +
    " BB";
  const uncertain = !!a?.uncertain;
  const same =
    r.loss === 0 &&
    r.chosen.startsWith(r.best.action) &&
    (!r.best.total || r.chosen === describe(r.best));
  const comparison = same
    ? (r.options
        .filter((o) => o.action !== r.best.action || o.total !== r.best.total)
        .sort((x, y) => y.ev - x.ev)[0] ?? r.best)
    : r.best;

  return (
    <div className="feedback">
      <div
        className={
          "grade " + (r.accepted ? "good" : uncertain ? "close" : "bad")
        }
      >
        {r.accepted ? <Check size={18} /> : <Crosshair size={18} />}
        {r.accepted
          ? "On strategy"
          : a?.uncertain
            ? "Close decision"
            : a?.focus || "Review this spot"}
      </div>
      <div className="pair">
        <span>You chose</span>
        <b>
          {r.chosen}
          {a && <small className="actionev">{signed(a.chosenEv)} EV</small>}
        </b>
      </div>
      <div className="pair">
        <span>{same ? "Next best" : "Highest EV"}</span>
        <b>
          {describe(comparison)}
          {a && <small className="actionev">{signed(comparison.ev)} EV</small>}
        </b>
      </div>
      <div className="metrics">
        {[
          [
            a?.engine === shoveSpot &&
            r.best.action !== "Call" &&
            r.options.some((o) => o.total > 0)
              ? "If called"
              : a
                ? "Range equity"
                : "Equity",
            pct(a?.rangeEquity ?? r.equity),
          ],
          [
            "Pot odds",
            r.odds &&
            !(a?.engine === shoveSpot && r.options.some((o) => o.total > 0))
              ? pct(r.odds)
              : "—",
          ],
          [uncertain ? "EV gap" : "EV lost", r.loss.toFixed(2) + " BB"],
        ].map(([k, v]) => (
          <div key={k}>
            <small>{k}</small>
            <b>{v}</b>
          </div>
        ))}
      </div>
      <p>
        {r.explanation} {r.sizing}
      </p>
      <details>
        <summary>Action frequencies &amp; EV</summary>
        <small>{a?.engine || "Legacy CFR+"} · Estimated strategy</small>
        {r.options.map((o) => (
          <div className="frequency" key={describe(o)}>
            <div>
              <b>{describe(o)}</b>
              <small
                title={
                  o.stderr
                    ? "Sampling standard error " + o.stderr.toFixed(2) + " BB"
                    : "Estimated expected value"
                }
              >
                {signed(o.ev)}
              </small>
              <strong>{pct(o.frequency)}</strong>
            </div>
            <div className="track">
              <i
                style={{
                  width: pct(o.frequency),
                  background:
                    o.action === "Fold"
                      ? "#93949d"
                      : o.total
                        ? "var(--accent)"
                        : "#deb770",
                }}
              />
            </div>
          </div>
        ))}

        <button className="quiet" onClick={() => setDetails(!details)}>
          <Info size={15} /> Solver details
        </button>
        {details &&
          (a ? (
            <SolverDetails report={r} analysis={a} />
          ) : (
            <p>
              This review used the older single-street model against a combined
              field. Replay it to run the new solver.
            </p>
          ))}
      </details>
    </div>
  );
}
