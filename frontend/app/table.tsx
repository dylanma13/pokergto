import { useState, useEffect, useRef, CSSProperties } from "react";
import { Card, PotChips } from "./art";
import { Hand, bb } from "./model";

export function Table({
  hand,
  review = false,
}: {
  hand: Hand;
  review?: boolean;
}) {
  const { seats, hero, board } = hand;
  const last = useRef<Hand | undefined>(undefined);
  const [flights, fly] = useState<
    { seat: number; id: number; delay: number }[]
  >([]);
  useEffect(() => {
    const previous = last.current;
    const recent = hand.log.slice(previous?.log.length || 0);
    const moving: { seat: number; id: number; delay: number }[] = [];
    for (const event of recent) {
      if (!/· (Bet|Raise|Call) /.test(event)) continue;
      const seat = seats.findIndex((s) => s.pos === event.split(" · ")[0]);
      if (seat >= 0)
        moving.push({
          seat,
          id: hand.step * 100 + moving.length,
          delay: Math.min(8, moving.length) * 100,
        });
    }
    last.current = hand;
    fly(moving);
    const timeout = setTimeout(() => fly([]), 1650);
    return () => clearTimeout(timeout);
  }, [hand]);

  return (
    <div className={"stage count" + seats.length}>
      {flights.map((f) => {
        const angle = ((f.seat - hero) * 2 * Math.PI) / seats.length;
        return (
          <div
            key={f.id}
            className="flyingchip"
            style={
              {
                "--cx": 50 - 37 * Math.sin(angle) + "%",
                "--cy": 50 + 33 * Math.cos(angle) + "%",
                animationDelay: f.delay + "ms",
              } as CSSProperties
            }
          >
            <i />
            <i />
            <i />
          </div>
        );
      })}
      <div className="rail">
        <div className="felt">
          <div className="line" />
        </div>
      </div>
      <div className="center">
        <div className="pot">
          <span className="poticon" key={hand.pot}>
            <PotChips />
          </span>
          Pot <b>{bb(hand.pot)} BB</b>
        </div>
        <div
          role="group"
          aria-label="Community cards"
          className={"board" + (board.length ? "" : " placeholder")}
        >
          {!board.length ? (
            <span aria-hidden="true" className="tablemark">
              NoLimit
            </span>
          ) : (
            Array.from({ length: 5 }, (_, i) =>
              board[i] ? (
                <Card code={board[i]} key={board[i]} />
              ) : (
                <div key={i} className="slot" />
              ),
            )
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
            style={{
              left: 50 - x * (seats.length > 6 ? 41 : 40) + "%",
              top: 50 + y * (seats.length > 6 ? 37 : 36) + "%",
            }}
          >
            {(!s.folded || you) && (
              <div
                className="pocket"
                role="group"
                aria-label={you ? "Your cards" : s.pos + " cards"}
              >
                <Card key={s.cards[0] || "back1"} code={s.cards[0]} />
                <Card key={s.cards[1] || "back2"} code={s.cards[1]} />
              </div>
            )}
            <div className="plate" title={s.profile}>
              <div>
                <span className="position">{s.pos}</span>
                <strong>
                  {s.profile === "Calling station" ? (
                    <>
                      <span className="longstyle">Calling station</span>
                      <span className="shortstyle">Station</span>
                    </>
                  ) : s.profile === "Recreational" ? (
                    <>
                      <span className="longstyle">Recreational</span>
                      <span className="shortstyle">Rec</span>
                    </>
                  ) : (
                    s.profile
                  )}
                </strong>
              </div>
              <b>
                {bb(s.stack)} <small>BB</small>
              </b>
              {i === 0 && <i className="dealer">D</i>}
            </div>
            <div className="actiontag">
              {you
                ? hand.done || review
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
