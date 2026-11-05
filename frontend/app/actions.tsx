import { useState, useEffect, CSSProperties } from "react";
import { Minus, Plus, Timer } from "lucide-react";
import { Card } from "./art";
import { Hand, bb, pct, shoveSpot } from "./model";

export function Actions({
  hand,
  busy,
  act,
  timed,
  paused,
}: {
  hand: Hand;
  busy: boolean;
  timed: boolean;
  paused: boolean;
  act: (action: string, total?: number) => void;
}) {
  const hero = hand.seats[hand.hero];
  const short = hand.settings.spot === shoveSpot;
  const jamOnly = short && hand.hero === 0;
  const clamp = (x: number) =>
    Math.max(hand.min, Math.min(hand.max, Math.round(x)));
  const preset = (p: number) =>
    clamp(hero.street + hand.call + (hand.pot + hand.call) * p);
  const opening = hand.street === "Preflop" && hand.raises === 0;
  const picks = opening ? [20, 25, 30, 40] : [0.33, 0.67, 1, 1.5];
  const [amount, setAmount] = useState(
    String(bb(opening ? clamp(25) : preset(0.67))),
  );
  const raw = Number(amount) * 10;
  const value = jamOnly ? hand.max : clamp(raw || 0);
  const invalid = !jamOnly && (!Number.isFinite(raw) || raw !== value);
  const bet = hand.raiseName;
  const [left, tick] = useState(20);
  useEffect(() => {
    if (!timed) {
      tick(20);
      return;
    }
    if (paused || busy || left <= 0) return;
    const id = setTimeout(() => tick((v) => Math.max(0, v - 1)), 1000);
    return () => clearTimeout(id);
  }, [timed, left, busy, paused]);
  useEffect(() => {
    const press = (e: KeyboardEvent) => {
      if (
        e.repeat ||
        e.isComposing ||
        e.defaultPrevented ||
        busy ||
        paused ||
        e.altKey ||
        e.ctrlKey ||
        e.metaKey ||
        e.shiftKey ||
        (e.target as HTMLElement)?.matches(
          "input,select,textarea,[contenteditable]",
        )
      )
        return;
      if (hand.canRaise && !jamOnly && /^[1-4]$/.test(e.key)) {
        const size = picks[Number(e.key) - 1];
        const target = opening ? clamp(size) : preset(size);
        if (target < hand.max) setAmount(String(bb(target)));
      }
      if (e.key.toLowerCase() === "f" && hand.call > 0) act("Fold");
      if (!jamOnly && e.key.toLowerCase() === "c")
        act(hand.call ? "Call" : "Check");
      if (e.key.toLowerCase() === "r" && hand.canRaise && !invalid)
        act(bet, value);
    };
    window.addEventListener("keydown", press);
    return () => window.removeEventListener("keydown", press);
  }, [jamOnly, busy, paused, invalid, act, hand, value, bet]);
  return (
    <section className="controls">
      <div className="actionhead">
        <h2>
          {short ? (jamOnly ? "Shove or fold" : "Call or fold") : "Your move"}
        </h2>
        {timed && (
          <div className={"clock " + (left < 6 ? "bad" : "")}>
            <Timer size={15} />
            {left ? left + "s" : "Time up"}
          </div>
        )}
      </div>
      <div className="mycards">
        <div className="mini">
          {hero.cards.map((c) => (
            <Card code={c} key={c} />
          ))}
        </div>
        <div>
          <b>{hand.strength}</b>
          {hand.draw && <small className="drawlabel">{hand.draw}</small>}
          {hand.drawDetail && (
            <small className="drawdetail">{hand.drawDetail}</small>
          )}
          <small>
            {hero.pos} · {bb(hero.stack)} BB left
          </small>
        </div>
      </div>
      {short && (
        <p className="shortintro">
          Heads-up · {hand.settings.depth} BB each.{" "}
          {jamOnly
            ? "You posted the small blind. The big blind can call or fold."
            : "The button moved all-in."}
        </p>
      )}
      <div className="price pair">
        <span>{jamOnly ? "Pot" : hand.call ? "To call" : "Check"}</span>
        <b>
          {jamOnly
            ? bb(hand.pot) + " BB"
            : hand.call
              ? bb(hand.call) + " BB"
              : "Free"}
        </b>
      </div>
      {hand.canRaise && !jamOnly && (
        <div className="size">
          <div className="pair">
            <span>{bet === "Raise" ? "Raise to" : "Bet size"}</span>
            <div className="inputrow">
              <button
                aria-label="Decrease size"
                onClick={() => setAmount(String(bb(clamp(value - 5))))}
              >
                <Minus size={15} />
              </button>
              <input
                aria-label="Bet size in big blinds"
                aria-invalid={invalid}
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
          </div>
          <input
            aria-label="Bet slider"
            aria-valuetext={bb(value) + " big blinds"}
            type="range"
            min={hand.min}
            max={hand.max}
            value={value}
            style={
              {
                "--fill": pct(
                  (value - hand.min) / Math.max(1, hand.max - hand.min),
                ),
              } as CSSProperties
            }
            onChange={(e) => setAmount(String(bb(+e.target.value)))}
          />
          <div className="presets">
            {picks.map((x, index) => {
              const size = opening ? clamp(x) : preset(x);
              if (size === hand.max || (size === hand.min && x !== picks[0]))
                return null;
              return (
                <button
                  key={x}
                  aria-keyshortcuts={String(index + 1)}
                  title={bb(size) + " BB · Press " + (index + 1) + " to select"}
                  aria-pressed={!invalid && value === size}
                  onClick={() => setAmount(String(bb(size)))}
                >
                  {opening ? bb(x) + "×" : pct(x)}
                </button>
              );
            })}
            <button
              aria-pressed={!invalid && value === hand.max}
              onClick={() => setAmount(String(bb(hand.max)))}
            >
              All-in
            </button>
          </div>
          {invalid && (
            <small className="warning">
              Enter {bb(hand.min)} to {bb(hand.max)} BB in tenths.
            </small>
          )}
        </div>
      )}
      <div
        className={
          "moves" + (!hand.call ? " free" : "") + (short ? " restricted" : "")
        }
      >
        {hand.call > 0 && (
          <button
            disabled={busy}
            className="fold"
            aria-keyshortcuts="F"
            onClick={() => act("Fold")}
          >
            Fold <kbd aria-hidden="true">F</kbd>
          </button>
        )}
        {!jamOnly && (
          <button
            disabled={busy}
            className="call"
            aria-keyshortcuts="C"
            onClick={() => act(hand.call ? "Call" : "Check")}
          >
            {hand.call ? "Call " + bb(hand.call) + " BB" : "Check"}{" "}
            <kbd aria-hidden="true">C</kbd>
          </button>
        )}
        {hand.canRaise && (
          <button
            className="primary"
            aria-keyshortcuts="R"
            disabled={busy || invalid}
            onClick={() => act(bet, value)}
          >
            {jamOnly ? "All-in" : bet === "Raise" ? "Raise to" : "Bet"}{" "}
            {bb(value)} BB <kbd aria-hidden="true">R</kbd>
          </button>
        )}
      </div>
    </section>
  );
}
