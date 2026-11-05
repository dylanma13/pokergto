import { useState } from "react";
import { Matchup, matchup } from "./library";
import { pct } from "./model";
import { Card } from "./art";

function Outcome({ value }: { value: Matchup }) {
  const { opponent, wins, ties, losses, next } = value;
  const count = wins + ties + losses;
  const equity = (wins + ties / 2) / count;
  return (
    <div aria-live="polite" className="matchresult">
      <div className="pair">
        <div className="mini">
          {opponent.map((code) => (
            <Card code={code} key={code} />
          ))}
        </div>
        <div>
          <small>Your equity</small>
          <b>{pct(equity)}</b>
        </div>
      </div>
      <div className="metrics">
        {(
          [
            ["Win", wins],
            ["Tie", ties],
            ["Lose", losses],
          ] as const
        ).map(([label, n]) => (
          <div key={label}>
            <small>{label}</small>
            <b>{pct(n / count)}</b>
          </div>
        ))}
      </div>
      <small>
        {count === 1
          ? "Final board"
          : count.toLocaleString() + " possible boards"}{" "}
        · Heads-up showdown
      </small>
      {next.length > 0 && (
        <details>
          <summary>Equity by {next.length === 45 ? "turn" : "river"}</summary>
          <p>
            Best cards first.{" "}
            {next.length === 45
              ? "Each turn averages all 44 possible rivers."
              : "A tied pot gives you 50%."}
          </p>
          <div className="nextcards">
            {next.map((n) => (
              <div key={n.card}>
                <Card code={n.card} />
                <small>{pct(n.equity)}</small>
              </div>
            ))}
          </div>
        </details>
      )}
    </div>
  );
}

export function MatchupForm({ id }: { id: number }) {
  const [cards, enter] = useState("");
  const [result, show] = useState<Matchup>();
  const [busy, lock] = useState(false);
  const [error, warn] = useState("");
  async function submit() {
    lock(true);
    warn("");
    show(undefined);
    try {
      show(await matchup(id, cards));
    } catch (e) {
      warn((e as Error).message);
    } finally {
      lock(false);
    }
  }
  return (
    <>
      <p>
        Test a hypothetical opponent using only your cards and the board at this
        decision. Other seats and future betting are excluded.
      </p>
      <form
        className="inline"
        onSubmit={(e) => {
          e.preventDefault();
          if (!busy && cards.trim()) submit();
        }}
      >
        <input
          aria-label="Opponent cards"
          placeholder="e.g. Ah Kd"
          value={cards}
          disabled={busy}
          maxLength={20}
          onChange={(e) => {
            enter(e.target.value);
            show(undefined);
            warn("");
          }}
        />
        <button disabled={busy || !cards.trim()}>
          {busy ? "Counting…" : "Check equity"}
        </button>
      </form>
      {error && <p role="alert">{error}</p>}
      {result && <Outcome value={result} />}
    </>
  );
}
