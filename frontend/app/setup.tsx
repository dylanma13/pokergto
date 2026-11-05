import { setups } from "./library";
import { useState, useEffect } from "react";
import { X, Trash2, ArrowRight } from "lucide-react";
import {
  Settings,
  depths,
  profiles,
  positions,
  friendly,
  SavedTable,
  defaults,
  shortStack,
  shortStacks,
  shoveSpot,
  regularTable,
} from "./model";
import { CardPicker } from "./card-picker";

export function Setup({
  initial,
  deal,
  busy,
}: {
  initial: Settings;
  deal: (s: Settings, count?: number) => void;
  busy: boolean;
}) {
  const [deferred, defer] = useState(
    () => localStorage.getItem("nolimit.coaching") === "end",
  );
  const [s, set] = useState(initial),
    [count, batch] = useState(0),
    [saved, list] = useState<SavedTable[]>([]),
    [title, name] = useState(""),
    [notice, msg] = useState(""),
    [saving, lock] = useState(false);
  const drill = s.mode === "Drill";
  const short = s.spot === shoveSpot;
  useEffect(() => {
    setups()
      .then(list)
      .catch((e) => msg(e.message));
  }, []);
  function change(p: Partial<Settings>) {
    if (p.mode || p.street || p.spot) {
      p.potBefore = 0;
      p.facingSize = 0;
    }
    set({ ...s, ...p });
    msg("");
  }
  function field(
    key:
      | "players"
      | "position"
      | "depth"
      | "opponentDepth"
      | "profile"
      | "spot"
      | "street"
      | "tolerance",
    label: string,
    values: (number | string)[],
    suffix = "",
  ) {
    return (
      <label>
        {label}
        <select
          aria-label={label}
          value={s[key]}
          onChange={(e) => {
            const v =
              typeof s[key] === "number" ? +e.target.value : e.target.value;
            const update: Partial<Settings> = { [key]: v };
            if (key === "players") {
              if (!positions(+v).includes(s.position))
                update.position = "Random";
              update.seats = Object.fromEntries(
                Object.entries(s.seats || {}).filter(([pos]) =>
                  positions(+v).includes(pos),
                ),
              );
            }
            if (short && key === "depth") update.opponentDepth = +v;
            if (key === "street") update.board = "";
            change(update);
          }}
        >
          {values.map((x) => (
            <option key={x} value={x}>
              {key === "opponentDepth" && x === 0
                ? "Mixed"
                : key === "position" && friendly[x] && x !== "Random"
                  ? friendly[x] + " (" + x + ")"
                  : x + suffix}
            </option>
          ))}
        </select>
      </label>
    );
  }
  async function save(remove?: string) {
    lock(true);
    msg("");
    try {
      const result = await setups(remove || title, remove ? undefined : s);
      list(result);
      name("");
      msg(remove ? "Setup removed." : "Setup saved.");
    } catch (e) {
      msg((e as Error).message);
    } finally {
      lock(false);
    }
  }
  const custom = !!s.potBefore;
  const canSize =
    drill &&
    ["Flop", "Turn", "River"].includes(s.street) &&
    ["Unopened", "Facing bet"].includes(s.spot);
  const overrides = Object.keys(s.seats || {}).filter(
    (x) => x !== s.position,
  ).length;
  return (
    <>
      <div className="body">
        {saved.length > 0 && (
          <details className="savedtables">
            <summary>My setups ({saved.length})</summary>
            {saved.map((t) => (
              <div key={t.title} className="pair">
                <button
                  className="quiet"
                  onClick={() => {
                    set(t.config);
                    msg("Loaded " + t.title);
                  }}
                >
                  {t.title}
                </button>
                <button
                  aria-label={"Remove " + t.title}
                  disabled={saving}
                  className="quiet"
                  onClick={() => {
                    if (window.confirm("Remove " + t.title + "?"))
                      save(t.title);
                  }}
                >
                  <Trash2 size={16} />
                </button>
              </div>
            ))}
          </details>
        )}
        <div className="segmented modes">
          <button
            className={drill && !short ? "on" : ""}
            onClick={() => set({ ...regularTable(s), mode: "Drill" })}
          >
            Quick drill
          </button>
          <button
            className={!drill ? "on" : ""}
            onClick={() =>
              set({
                ...regularTable(s),
                potBefore: 0,
                facingSize: 0,
                mode: "Hand",
                board: "",
                street: "Random",
                spot: "Random",
              })
            }
          >
            Full hand
          </button>
          <button
            className={short ? "on" : ""}
            onClick={() => !short && set(shortStack())}
          >
            Shove or fold
          </button>
        </div>
        {short ? (
          <>
            <p>
              Heads-up with equal stacks. Shove or fold on the button, then
              practice calling or folding in the big blind. No antes or rake.
            </p>
            <div className="fields">
              {field("position", "Position", positions(2))}
              {field("depth", "Starting stack", shortStacks, " BB")}
              <label>
                Practice length
                <select value={count} onChange={(e) => batch(+e.target.value)}>
                  <option value={0}>Open practice</option>
                  {[5, 10, 20, 50].map((n) => (
                    <option key={n} value={n}>
                      {n} decisions
                    </option>
                  ))}
                </select>
              </label>
            </div>
            <p>
              These limited choices stay out of opponent learning. See the full
              strategy in Range chart.
            </p>
          </>
        ) : (
          <>
            <p>
              {drill
                ? "Practice one decision at a time."
                : "Play from the blinds through the end of the hand."}
            </p>
            <div className="fields">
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
              {field("players", "Players", [2, 3, 4, 5, 6, 7, 8, 9])}
              {field("position", "Your position", positions(s.players))}
              {field("depth", "Your stack", depths, " BB")}
              {field("opponentDepth", "Opponent stacks", [0, ...depths], " BB")}
              {field("profile", "Opponent style", profiles)}
              {!drill && (
                <label>
                  Coaching
                  <select
                    aria-label="Coaching"
                    value={deferred ? "end" : "immediate"}
                    onChange={(e) => defer(e.target.value === "end")}
                  >
                    <option value="immediate">After each move</option>
                    <option value="end">At end of hand</option>
                  </select>
                </label>
              )}
              {drill && (
                <label>
                  Length
                  <select
                    value={count}
                    onChange={(e) => batch(+e.target.value)}
                  >
                    {[0, 5, 10, 20].map((x) => (
                      <option key={x} value={x}>
                        {x ? x + " decisions" : "Open practice"}
                      </option>
                    ))}
                  </select>
                </label>
              )}
            </div>
            <div className="mix">
              <label>
                Deal style
                <select
                  aria-label="Deal style"
                  value={s.natural ? "natural" : "balanced"}
                  onChange={(e) =>
                    change({ natural: e.target.value === "natural" })
                  }
                >
                  <option value="balanced">Balanced practice</option>
                  <option value="natural">Natural shuffle</option>
                </select>
              </label>
              <small>
                {s.hole || s.board
                  ? "Chosen cards take priority. Other cards are shuffled."
                  : s.natural
                    ? "Cards come straight from a shuffled deck."
                    : drill
                      ? s.street === "Preflop"
                        ? "Mix weak, marginal, strong and premium starting hands."
                        : s.street === "River"
                          ? "Mix misses, pairs and stronger made hands."
                          : "Mix missed flops, draws and made hands. Random positions cycle through every seat."
                      : "Mix weak and strong starting hands. The board is always shuffled."}
              </small>
              {drill &&
                s.players > 2 &&
                s.street !== "Preflop" &&
                (custom || Object.keys(s.seats || {}).length ? (
                  <small>
                    Custom pots and individual seats keep everyone in after the
                    flop.
                  </small>
                ) : (
                  <label className="livefield">
                    <input
                      type="checkbox"
                      checked={!!s.allLive}
                      onChange={(e) => change({ allLive: e.target.checked })}
                    />{" "}
                    Keep all {s.players} players in postflop
                  </label>
                ))}
            </div>
            <details>
              <summary>
                Choose cards{" "}
                <small>
                  {[s.hole, s.board].filter(Boolean).join(" / ") || "Random"}
                </small>
              </summary>
              <CardPicker s={s} set={set} />
              {drill && ["Random", "Preflop"].includes(s.street) && (
                <small>Pick Flop, Turn or River above to set the board.</small>
              )}
            </details>
            {canSize && (
              <details>
                <summary>
                  Pot and bet size{" "}
                  <small>
                    {custom
                      ? s.potBefore === -1
                        ? "Enter amount"
                        : (s.potBefore || 0) / 10 + " BB pot"
                      : "Automatic"}
                  </small>
                </summary>
                <label className="tick">
                  <input
                    type="checkbox"
                    checked={custom}
                    onChange={(e) =>
                      change({
                        potBefore: e.target.checked ? s.players * 25 : 0,
                        facingSize:
                          e.target.checked && s.spot === "Facing bet"
                            ? Math.round(s.players * 12.5)
                            : 0,
                      })
                    }
                  />
                  Set amounts in big blinds
                </label>
                {custom && (
                  <>
                    <div className="fields">
                      <label>
                        Pot before the bet
                        <input
                          type="number"
                          min={s.players}
                          step="0.1"
                          value={
                            s.potBefore === -1 ? "" : (s.potBefore || 0) / 10
                          }
                          onChange={(e) =>
                            change({
                              potBefore:
                                e.target.value === ""
                                  ? -1
                                  : Math.round(10 * Number(e.target.value)) ||
                                    -1,
                            })
                          }
                        />
                      </label>
                      {s.spot === "Facing bet" && (
                        <label>
                          Bet to call
                          <input
                            type="number"
                            min={1}
                            step="0.1"
                            value={s.facingSize ? s.facingSize / 10 : ""}
                            onChange={(e) =>
                              change({
                                facingSize: Math.round(
                                  10 * Number(e.target.value),
                                ),
                              })
                            }
                          />
                        </label>
                      )}
                    </div>
                    <small>
                      Prior contributions split evenly. Allow at least 1 BB per
                      player and enough chips for the bet.
                    </small>
                  </>
                )}
              </details>
            )}
            <details>
              <summary>
                Individual opponents{" "}
                <small>
                  {overrides ? overrides + " custom" : "Table defaults"}
                </small>
              </summary>
              <p>
                These seats override the table defaults. Your own seat always
                uses your stack.
              </p>
              {positions(s.players)
                .slice(1)
                .filter((pos) => pos !== s.position)
                .map((pos) => {
                  const custom = s.seats?.[pos],
                    config = custom || {
                      profile: s.profile,
                      depth: s.opponentDepth,
                    };
                  function edit(p?: Partial<typeof config>) {
                    const seats = { ...s.seats };
                    if (p) seats[pos] = { ...config, ...p };
                    else delete seats[pos];
                    change({ seats });
                  }
                  return (
                    <div className="person" key={pos}>
                      <b>{pos}</b>
                      <select
                        aria-label={pos + " stack"}
                        value={config.depth}
                        onChange={(e) => edit({ depth: +e.target.value })}
                      >
                        {[0, ...depths].map((x) => (
                          <option key={x} value={x}>
                            {x ? x + " BB" : "Mixed"}
                          </option>
                        ))}
                      </select>
                      <select
                        aria-label={pos + " style"}
                        value={config.profile}
                        onChange={(e) => edit({ profile: e.target.value })}
                      >
                        {profiles.map((x) => (
                          <option key={x}>{x}</option>
                        ))}
                      </select>
                      <button
                        disabled={!custom}
                        aria-label={"Reset " + pos}
                        className="quiet"
                        onClick={() => edit()}
                      >
                        <X size={15} />
                      </button>
                    </div>
                  );
                })}
            </details>
            <details>
              <summary>
                Grading{" "}
                <small>
                  ±{s.tolerance}%{s.deep ? " · Deep" : ""}
                  {s.exploit ? " · By style" : ""}
                </small>
              </summary>
              {field(
                "tolerance",
                "Bet size tolerance",
                [0, 5, 10, 15, 20, 25, 30, 35, 40],
                "%",
              )}
              <p>
                A bet within this percentage of a recommended size counts as
                correct.
              </p>
              <label className="tick">
                <input
                  type="checkbox"
                  checked={s.exploit}
                  onChange={(e) => change({ exploit: e.target.checked })}
                />
                Adjust advice to opponent styles
              </label>
              <label className="tick">
                <input
                  type="checkbox"
                  checked={s.deep}
                  onChange={(e) => change({ deep: e.target.checked })}
                />
                Deep analysis (slower)
              </label>
            </details>
          </>
        )}
        <label className="tick decksetting">
          <input
            type="checkbox"
            defaultChecked={document.documentElement.dataset.deck === "four"}
            onChange={(e) => {
              const deck = e.target.checked ? "four" : "classic";
              document.documentElement.dataset.deck = deck;
              localStorage.setItem("nolimit.deck", deck);
            }}
          />
          Four-color deck
        </label>
        <details>
          <summary>Save this setup</summary>
          <div className="inline">
            <input
              aria-label="Setup name"
              value={title}
              maxLength={48}
              onChange={(e) => name(e.target.value)}
              placeholder="e.g. Button against a raise"
            />
            <button disabled={saving || !title.trim()} onClick={() => save()}>
              Save
            </button>
          </div>
        </details>
      </div>
      <footer>
        {notice && <p role="status">{notice}</p>}
        <div className="pair">
          <button
            className="quiet"
            onClick={() => {
              set({ ...defaults, mode: s.mode });
              defer(false);
              batch(0);
              msg("");
            }}
          >
            Reset
          </button>
          <button
            className="primary"
            disabled={busy}
            onClick={() => {
              if (!drill)
                localStorage.setItem(
                  "nolimit.coaching",
                  deferred ? "end" : "immediate",
                );
              deal(s, drill ? count : 0);
            }}
          >
            {drill ? (count ? "Start set" : "Deal drill") : "Deal hand"}{" "}
            <ArrowRight size={17} />
          </button>
        </div>
      </footer>
    </>
  );
}
