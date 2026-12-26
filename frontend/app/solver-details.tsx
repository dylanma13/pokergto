import { Report, Analysis, pct, shoveSpot } from "./model";
export function SolverDetails({
  report: r,
  analysis: a,
}: {
  report: Report;
  analysis: Analysis;
}) {
  return (
    <div className="explain">
      <div className="pair">
        <span>Random-hand equity</span>
        <b>{pct(r.equity)}</b>
      </div>
      <div className="pair">
        <span>Your action EV</span>
        <b>{a.chosenEv.toFixed(2)} BB</b>
      </div>
      {a.nashConv === null && !a.enumerated && (
        <div className="pair">
          <span>Sampling std. error</span>
          <b>{a.chosenError.toFixed(2)} BB</b>
        </div>
      )}
      {!!a.gapError && (
        <div className="pair">
          <span>EV gap std. error</span>
          <b>{a.gapError.toFixed(2)} BB</b>
        </div>
      )}
      {a.engine === shoveSpot && (
        <p>
          Equal stacks, blinds of 0.5 and 1 BB, no antes or rake. The button can
          shove or fold. The big blind can call or fold.
        </p>
      )}
      {a.exactEquity && (
        <p>
          Equity counts all {r.samples.toLocaleString()} legal hands and
          runouts. Opponent hands are weighted by their ranges, accounting for
          card removal.
        </p>
      )}
      {a.custom && (
        <p>The solver included your bet size alongside its usual sizes.</p>
      )}
      {a.iterations > 0 && (
        <div className="pair">
          <span>Iterations</span>
          <b>{a.iterations.toLocaleString()}</b>
        </div>
      )}
      <div className="pair">
        <span>{a.enumerated ? "Outcomes checked" : "Evaluation samples"}</span>
        <b>{a.rollouts.toLocaleString()}</b>
      </div>
      <div className="pair">
        <span>Strategy states</span>
        <b>{a.states.toLocaleString()}</b>
      </div>
      {a.engine === "All-in enumeration" ? (
        <p>
          All compatible opponent hands and remaining boards are counted. The
          exact result depends on the modeled range.
        </p>
      ) : a.nashConv !== null ? (
        <>
          <div className="pair">
            <span>NashConv</span>
            <b>{a.nashConv.toFixed(a.engine === shoveSpot ? 6 : 4)} BB</b>
          </div>
          <p>
            NashConv measures the combined gain from the best response for each
            player, within this size grid and range model.
          </p>
        </>
      ) : (
        <>
          <div className="pair">
            <span>Training drift</span>
            <b>{a.drift === null ? "—" : pct(a.drift)}</b>
          </div>
          <p>
            {a.engine === "Profile response"
              ? "Opponents follow their selected style."
              : "Players learn sampled responses."}{" "}
            {a.enumerated
              ? "The solver evaluates the trained strategy over every legal deal and betting response."
              : "The solver tests each action on the same sampled deals."}{" "}
            The bet sizes and number of raises are limited. Training drift shows
            how much the action frequencies changed after the halfway point. A
            low value alone doesn’t prove optimal play.
          </p>
        </>
      )}
      {!!a.checkpoints?.length && (
        <section className="strategytrace">
          <h3>Strategy over time</h3>
          <small>
            {a.nashConv !== null
              ? "The solver keeps the lowest gap measured for both ranges. Each bar shows your hand at that checkpoint."
              : "Early bars show how the strategy for similar hands evolved. The last bar includes the evaluation of your exact cards."}
          </small>
          <div className="tracekey">
            <span>Fold</span>
            <span>Check / call</span>
            <span>Bet / raise</span>
          </div>
          {a.checkpoints.map((point) => {
            const best =
              point.gap !== null &&
              point.gap === a.nashConv &&
              point ===
                a.checkpoints?.filter((item) => item.gap === a.nashConv).at(-1);
            const label =
              pct(point.fold) +
              " fold, " +
              pct(point.passive) +
              " check or call, " +
              pct(point.raise) +
              " bet or raise";
            return (
              <div className="tracepoint" key={point.iterations}>
                <small>{point.iterations.toLocaleString()}</small>
                <div
                  className="tracebar"
                  role="img"
                  aria-label={label}
                  title={label}
                >
                  {[point.fold, point.passive, point.raise].map((v, i) => (
                    <span key={i} style={{ width: v * 100 + "%" }}>
                      {v > 0.23 ? Math.round(100 * v) + "%" : ""}
                    </span>
                  ))}
                </div>
                {point.gap !== null && (
                  <small className={best ? "selectedgap" : ""}>
                    {best ? "✓ " : ""}
                    {point.gap.toFixed(a.engine === shoveSpot ? 6 : 4)}
                  </small>
                )}
              </div>
            );
          })}
          <small>
            Iterations {a.nashConv !== null ? "· Gap in BB · ✓ Selected" : ""}
          </small>
        </section>
      )}
      {a.ranges.length > 0 && (
        <>
          <div className="overline">Opponent ranges</div>
          {a.ranges.map((s) => (
            <div key={s.pos} className="pair">
              <span>
                {s.pos} · {s.style}
              </span>
              <b>{Math.round(s.combos)} combos</b>
            </div>
          ))}
          <p>
            Effective combinations show how concentrated each modeled range is
            after blockers and prior actions. More weight on a few hands means
            fewer effective combinations.
          </p>
        </>
      )}
      <p>
        Actions within 0.5% of the pot or 0.025 BB of the best EV qualify,
        whichever allows more room. Moves played at least 4% of the time get a
        wider margin. For sampled deals, the margin accounts for how much the EV
        difference varies. Bet size tolerance uses the total your opponents can
        match.
      </p>
    </div>
  );
}
