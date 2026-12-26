import { useState } from "react";
import { Card } from "./art";
import type { Settings } from "./model";

const ranks = "AKQJT98765432",
  suits = "shdc";
const split = (s: string) =>
  (s || "")
    .replaceAll("10", "T")
    .match(/[2-9tjQkA][shdc]/gi)
    ?.map((c) => c[0].toUpperCase() + c[1].toLowerCase()) || [];
export function CardPicker({
  s,
  set,
}: {
  s: Settings;
  set: (s: Settings) => void;
}) {
  const board =
    s.mode === "Drill" ? ["Flop", "Turn", "River"].indexOf(s.street) + 3 : 2;
  const [key, pick] = useState<"hole" | "board">("hole");
  const [suitTab, switchSuit] = useState("s");
  const target = board === 2 ? "hole" : key;
  const selected = split(s[target]),
    max = target === "hole" ? 2 : board;
  const used = split(s[target === "hole" ? "board" : "hole"]);
  return (
    <div className="cardselect">
      <div className="choices">
        {(["hole", "board"] as const).map((k) =>
          k === "board" && board === 2 ? null : (
            <button key={k} aria-pressed={target === k} onClick={() => pick(k)}>
              {k === "hole" ? "Your cards" : "Board"} <b>{s[k] || "Random"}</b>
            </button>
          ),
        )}
        <button className="quiet" onClick={() => set({ ...s, [target]: "" })}>
          Clear
        </button>
      </div>
      <small>Choose {max} cards or leave empty for a random deal.</small>
      <div className="suitrow">
        {[...suits].map((x, i) => (
          <button
            key={x}
            aria-label={["Spades", "Hearts", "Diamonds", "Clubs"][i]}
            aria-pressed={suitTab === x}
            onClick={() => switchSuit(x)}
          >
            {"♠♥♦♣"[i]}
          </button>
        ))}
      </div>
      <div className="deck">
        {[...suits].flatMap((suit) =>
          [...ranks].map((rank) => {
            const card = rank + suit,
              chosen = selected.includes(card);
            return (
              <button
                key={card}
                className={suitTab === suit ? "shown" : ""}
                aria-label={card}
                aria-pressed={chosen}
                disabled={
                  used.includes(card) || (!chosen && selected.length >= max)
                }
                onClick={() => {
                  const value = chosen
                    ? selected.filter((x) => x !== card)
                    : [...selected, card];
                  set({ ...s, [target]: value.join(" ") });
                  if (
                    value.length === 2 &&
                    target === "hole" &&
                    board > 2 &&
                    !s.board
                  )
                    pick("board");
                }}
              >
                <Card code={card} />
              </button>
            );
          }),
        )}
      </div>
    </div>
  );
}
