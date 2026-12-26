import { MatchupForm } from "./matchup";
import { useState } from "react";
import { compare } from "./library";
import { describe, pct, profiles, Report } from "./model";

export function Compare({ id, report }: { id: number; report: Report }) {
  const [exact, setExact] = useState(false);
  const [style, select] = useState("Nit");
  const [result, show] = useState<Report>();
  const [busy, lock] = useState(false);
  const [error, warn] = useState("");
  async function calculate() {
    lock(true);
    warn("");
    show(undefined);
    try {
      show(await compare(id, style));
    } catch (e) {
      warn((e as Error).message);
    } finally {
      lock(false);
    }
  }
  const original = report.analysis;
  if (!original) return null;
  const revised = result?.analysis;
  return (
    <details className="compare">
      <summary>Compare opponents</summary>
      <div className="segmented">
        <button
          className={!exact ? "on" : ""}
          aria-pressed={!exact}
          onClick={() => setExact(false)}
        >
          Playing style
        </button>
        <button
          className={exact ? "on" : ""}
          aria-pressed={exact}
          onClick={() => setExact(true)}
        >
          Exact hand
        </button>
      </div>
      {exact ? (
        <MatchupForm id={id} />
      ) : (
        <>
          <p>
            Replay the analysis with every opponent using the same style. Your
            score and history stay unchanged.
          </p>
          <div className="inline">
            <select
              aria-label="Comparison style"
              value={style}
              disabled={busy}
              onChange={(e) => {
                select(e.target.value);
                show(undefined);
                warn("");
              }}
            >
              {profiles.slice(1).map((name) => (
                <option value={name} key={name}>
                  {name === "GTO" ? "Baseline" : name}
                </option>
              ))}
            </select>
            <button disabled={busy} onClick={calculate}>
              {busy ? "Solving…" : "Compare"}
            </button>
          </div>
          {error && <p role="alert">{error}</p>}
          {result && revised && (
            <div aria-live="polite">
              <div className="compared">
                <small>Same move</small>
                <small>Original</small>
                <small>{style === "GTO" ? "Baseline" : style}</small>
                <span>Best action</span>
                <b>{describe(report.best)}</b>
                <b>{describe(result.best)}</b>
                <span>Your EV</span>
                <b>{original.chosenEv.toFixed(2)} BB</b>
                <b>{revised.chosenEv.toFixed(2)} BB</b>
                <span>Equity</span>
                <b>{pct(original.rangeEquity)}</b>
                <b>{pct(revised.rangeEquity)}</b>
              </div>
              <p>{result.explanation}</p>
              <small>
                Uses the standard analysis budget. Close estimates can change
                with more samples.
              </small>
            </div>
          )}
        </>
      )}
    </details>
  );
}
