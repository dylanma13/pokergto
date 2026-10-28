import { useState } from "react";
import {
  Activity,
  ArrowRight,
  Check,
  Crosshair,
  Info,
  Minus,
  Plus,
  X,
  Zap,
} from "lucide-react";
import { Card, PotChips } from "./art";
import {
  Hand,
  Report,
  Settings,
  bb,
  pct,
  depths,
  positions,
  profiles,
  describe,
} from "./model";

export function Table({ hand }: { hand: Hand }) {
  const { seats, hero, board } = hand;
  return (
    <div className={"stage count" + seats.length}>
      <div className="rail">
        <div className="felt">
          <div className="line" />
        </div>
      </div>
      <div className="center">
        <div className="pot">
          <PotChips />
          Pot <b>{bb(hand.pot)} BB</b>
        </div>
        <div className="board">
          {Array.from({ length: 5 }, (_, i) =>
            board[i] ? (
              <Card code={board[i]} key={board[i]} />
            ) : (
              <div key={i} className="slot" />
            ),
          )}
        </div>
        <div className="street">{hand.street}</div>
      </div>
      {seats.map((s, i) => {
        const you = i === hero;
        const theta = ((i - hero) * 2 * Math.PI) / seats.length;
        const x = Math.sin(theta),
          y = Math.cos(theta);
        return (
          <div
            key={i}
            className={
              "seat " +
              (you ? "you " : "") +
              (s.folded ? "folded " : "") +
              (y < -0.42 ? "north" : y > 0.42 ? "south" : "side")
            }
            style={{ left: 50 - x * 40.5 + "%", top: 50 + y * 36 + "%" }}
          >
            {(!s.folded || you) && (
              <div className="pocket">
                <Card code={s.cards[0]} />
                <Card code={s.cards[1]} />
              </div>
            )}
            <div className="plate" title={s.profile}>
              <div>
                <span className="position">{s.pos}</span>
                <strong>{s.profile}</strong>
              </div>
              <b>
                {bb(s.stack)} <small>BB</small>
              </b>
              {i === 0 && <i className="dealer">D</i>}
            </div>
            <div className="actiontag">
              {you
                ? hand.done
                  ? hand.strength
                  : "Your turn"
                : s.label || (s.street > 0 ? bb(s.street) + " BB" : "")}
            </div>
          </div>
        );
      })}
    </div>
  );
}

export function Actions({
  hand,
  busy,
  act,
}: {
  hand: Hand;
  busy: boolean;
  act: (action: string, total?: number) => void;
}) {
  const hero = hand.seats[hand.hero];
  const clamp = (x: number) =>
    Math.max(hand.min, Math.min(hand.max, Math.round(x)));
  const preset = (p: number) =>
    clamp(hero.street + hand.call + (hand.pot + hand.call) * p);
  const [amount, setAmount] = useState(String(bb(preset(0.67))));
  const raw = Number(amount) * 10;
  const value = clamp(raw || 0);
  const invalid = !Number.isFinite(raw) || raw !== value;
  const bet = hand.raiseName;
  return (
    <section className="controls">
      <div className="actionhead">
        <b>{hand.strength}</b>
        <span>
          {hand.call ? "To call " + bb(hand.call) + " BB" : "Free to check"}
        </span>
      </div>
      {hand.canRaise && (
        <>
          <div className="size">
            <div className="inputrow">
              <button
                aria-label="Decrease size"
                onClick={() => setAmount(String(bb(clamp(value - 5))))}
              >
                <Minus size={15} />
              </button>
              <input
                aria-label="Bet size in big blinds"
                type="number"
                min={bb(hand.min)}
                max={bb(hand.max)}
                step=".1"
                value={amount}
                onChange={(e) => setAmount(e.target.value)}
              />
              <span>BB</span>
              <button
                aria-label="Increase size"
                onClick={() => setAmount(String(bb(clamp(value + 5))))}
              >
                <Plus size={15} />
              </button>
            </div>
            <input
              aria-label="Bet slider"
              type="range"
              min={hand.min}
              max={hand.max}
              value={value}
              onChange={(e) => setAmount(String(bb(+e.target.value)))}
            />
            <div className="presets">
              {[0.33, 0.5, 0.75, 1].map((x) => (
                <button
                  key={x}
                  onClick={() => setAmount(String(bb(preset(x))))}
                >
                  {pct(x)}
                </button>
              ))}
              <button onClick={() => setAmount(String(bb(hand.max)))}>
                All-in
              </button>
            </div>
          </div>
          {invalid && (
            <small className="warning">
              Enter {bb(hand.min)} to {bb(hand.max)} BB in tenths.
            </small>
          )}
        </>
      )}
      <div className="moves">
        {hand.call > 0 && (
          <button disabled={busy} className="fold" onClick={() => act("Fold")}>
            Fold
          </button>
        )}
        <button
          disabled={busy}
          className="call"
          onClick={() => act(hand.call ? "Call" : "Check")}
        >
          {hand.call ? "Call " + bb(hand.call) + " BB" : "Check"}
        </button>
        {hand.canRaise && (
          <button
            className="primary"
            disabled={busy || invalid}
            onClick={() => act(bet, value)}
          >
            {bet}
            {bet === "Raise" ? " to" : ""} {bb(value)} BB
          </button>
        )}
      </div>
    </section>
  );
}

export function Feedback({ report: r }: { report: Report }) {
  const [details, setDetails] = useState(false);
  return (
    <div className="feedback">
      <div className={"grade " + (r.accepted ? "good" : "bad")}>
        {r.accepted ? <Check size={18} /> : <Crosshair size={18} />}
        {r.accepted ? "On strategy" : "Review this spot"}
      </div>
      <div className="pair">
        <span>You chose</span>
        <b>{r.chosen}</b>
      </div>
      <div className="pair">
        <span>Highest model EV</span>
        <b>{describe(r.best)}</b>
      </div>
      <div className="metrics">
        {[
          ["Equity", pct(r.equity)],
          ["Pot odds", pct(r.odds)],
          ["EV lost", r.loss.toFixed(2) + " BB"],
        ].map(([k, v]) => (
          <div key={k}>
            <small>{k}</small>
            <strong>{v}</strong>
          </div>
        ))}
      </div>
      <div className="overline">CFR+ strategy estimate</div>
      {r.options.map((o) => (
        <div className="frequency" key={describe(o)}>
          <div>
            <b>{describe(o)}</b>
            <small>{o.ev.toFixed(2)} BB</small>
            <strong>{pct(o.frequency)}</strong>
          </div>
          <div className="track">
            <i
              style={{
                width: pct(o.frequency),
                background:
                  o.action === "Fold"
                    ? "#ed8084"
                    : o.total
                      ? "#e9bb71"
                      : "var(--mint)",
              }}
            />
          </div>
        </div>
      ))}
      <p>
        {r.explanation} {r.sizing}
      </p>
      <button className="quiet" onClick={() => setDetails(!details)}>
        <Info size={15} /> How to read these numbers
      </button>
      {details && (
        <p>
          Equity uses{" "}
          {r.samples === 990
            ? "all 990 heads-up river holdings"
            : "8,000 sampled showdowns"}{" "}
          against random hands. CFR+ uses 16 strength levels, a limited sizing
          grid and one street. Multiple opponents become one field. The model
          ignores previous ranges, future streets, side pots and bot
          personalities. Values are estimates in BB from this decision. A move
          qualifies at 4% frequency or within 0.5% of the pot (minimum 0.025 BB)
          of the best EV. Sizing tolerance applies to total effective size. An
          off-size move can miss even with low estimated EV loss.
        </p>
      )}
    </div>
  );
}

export function Setup({
  initial,
  close,
  deal,
  busy,
}: {
  initial: Settings;
  close: () => void;
  deal: (s: Settings) => void;
  busy: boolean;
}) {
  const [s, set] = useState(initial);
  const drill = s.mode === "Drill";
  function field(
    key: keyof Settings,
    label: string,
    options: (string | number)[],
    suffix = "",
  ) {
    return (
      <label>
        {label}
        <select
          aria-label={label}
          value={s[key]}
          onChange={(e) => {
            const value =
              typeof s[key] === "number" ? +e.target.value : e.target.value;
            const next = { ...s, [key]: value };
            if (key === "players" && !positions(+value).includes(s.position))
              next.position = "Random";
            if (key === "street") next.board = "";
            set(next);
          }}
        >
          {options.map((x) => (
            <option key={x} value={x}>
              {x === 0 ? "Mixed" : x + suffix}
            </option>
          ))}
        </select>
      </label>
    );
  }
  return (
    <div
      className="overlay"
      onMouseDown={(e) => {
        if (e.target === e.currentTarget) close();
      }}
    >
      <section
        className="modal panel"
        role="dialog"
        aria-modal="true"
        aria-label="Table settings"
      >
        <header>
          <h2>Table settings</h2>
          <button aria-label="Close settings" onClick={close}>
            <X size={20} />
          </button>
        </header>
        <div className="tabs">
          <button
            className={!drill ? "selected" : ""}
            onClick={() => set({ ...s, mode: "Hand", board: "" })}
          >
            <Activity size={16} />
            Full hand
          </button>
          <button
            className={drill ? "selected" : ""}
            onClick={() => set({ ...s, mode: "Drill" })}
          >
            <Zap size={16} />
            Single decision
          </button>
        </div>
        <p>
          {drill
            ? "Play one constructed spot. Randomize it or set the cards and action."
            : "Play from the blinds until you fold or the hand ends."}
        </p>
        <div className="fields">
          {field("players", "Players", [2, 3, 4, 5, 6, 7, 8, 9])}
          {field("position", "Your position", positions(s.players))}
          {field("depth", "Your stack", depths, " BB")}
          {field("opponentDepth", "Opponent stacks", [0, ...depths], " BB")}
          {field("profile", "Opponent style", profiles)}
          {field(
            "tolerance",
            "Size tolerance",
            [0, 5, 10, 15, 20, 25, 30, 40],
            "%",
          )}
          {drill && (
            <>
              {field("street", "Street", [
                "Random",
                "Preflop",
                "Flop",
                "Turn",
                "River",
              ])}
              {field("spot", "Action", [
                "Random",
                "Unopened",
                "Facing bet",
                "3-bet",
                "4-bet",
              ])}
            </>
          )}
          <label>
            Hole cards <small>Optional</small>
            <input
              placeholder="As Kh"
              maxLength={10}
              value={s.hole}
              onChange={(e) => set({ ...s, hole: e.target.value })}
            />
          </label>
          {drill && !["Random", "Preflop"].includes(s.street) && (
            <label>
              Board <small>Optional</small>
              <input
                placeholder="7s 8h Kc"
                value={s.board}
                onChange={(e) => set({ ...s, board: e.target.value })}
              />
            </label>
          )}
        </div>
        <p>
          Dealing replaces the current hand. Graded decisions stay in History.
        </p>
        <button
          className="primary full"
          disabled={busy}
          onClick={() => deal(s)}
        >
          Deal {drill ? "decision" : "hand"} <ArrowRight size={17} />
        </button>
      </section>
    </div>
  );
}
