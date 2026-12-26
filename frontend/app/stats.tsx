import { useEffect, useState } from "react";
import {
  RotateCcw,
  SlidersHorizontal,
  ChevronRight,
  X,
  Check,
  Bookmark,
} from "lucide-react";
import { Entry, positions, depths } from "./model";
import * as library from "./library";
import { Card } from "./art";
import { DecisionDialog } from "./decision-dialog";

export function HistoryList({
  replay,
  error,
  changed,
  practice,
}: {
  practice: (ids: number[]) => void;
  replay: (id: number) => void;
  error: (e: unknown) => void;
  changed: (r: Entry) => void;
}) {
  const [rows, fill] = useState<Entry[]>([]),
    [busy, lock] = useState(true),
    [more, setMore] = useState(false),
    [expand, toggle] = useState(false);
  const [tab, choose] = useState("All"),
    [search, type] = useState(""),
    [query, find] = useState("");
  const [filters, set] = useState({
    street: "",
    pos: "",
    depth: "0",
    source: "",
    order: "Latest",
  });
  const [detail, review] = useState<number>();
  useEffect(() => {
    const t = setTimeout(() => find(search), 230);
    return () => clearTimeout(t);
  }, [search]);
  function route(offset = 0) {
    return new URLSearchParams({
      ...filters,
      worst: String(filters.order === "Highest loss"),
      saved: String(tab === "Saved"),
      mistakes: String(tab === "Mistakes"),
      query,
      offset: String(offset),
    }).toString();
  }
  const path = route();
  useEffect(() => {
    let alive = true;
    lock(true);
    setMore(false);
    library
      .history(path)
      .then((h) => {
        if (alive) {
          fill(h.rows);
          setMore(h.rows.length === 100);
        }
      })
      .catch((e) => {
        if (alive) error(e);
      })
      .finally(() => {
        if (alive) lock(false);
      });
    return () => {
      alive = false;
    };
  }, [path]);
  async function load() {
    lock(true);
    try {
      const h = await library.history(route(rows.length));
      fill([...rows, ...h.rows]);
      setMore(h.rows.length === 100);
    } catch (e) {
      error(e);
    } finally {
      lock(false);
    }
  }
  function update(r: Entry) {
    fill(
      rows
        .map((x) => (x.id === r.id ? r : x))
        .filter((x) => tab !== "Saved" || x.bookmarked),
    );
    changed(r);
  }
  return (
    <section className="list">
      <header>
        <h2>Decisions</h2>
        <div className="segmented">
          {["All", "Mistakes", "Saved"].map((n) => (
            <button
              key={n}
              className={tab === n ? "on" : ""}
              onClick={() => choose(n)}
            >
              {n}
            </button>
          ))}
        </div>
        <button
          aria-expanded={expand}
          className="filter"
          onClick={() => toggle(!expand)}
        >
          <SlidersHorizontal size={15} />
          Filters
        </button>
      </header>
      {expand && (
        <div className="historyfilters">
          <input
            type="search"
            aria-label="Search hands or notes"
            placeholder="Hand ID, cards, notes"
            value={search}
            maxLength={100}
            onChange={(e) => type(e.target.value)}
          />
          {(
            [
              ["street", "All streets", ["Preflop", "Flop", "Turn", "River"]],
              ["pos", "All seats", positions(9).slice(1)],
              ["depth", "All stacks", depths],
              ["source", "All sources", ["Practice", "Imported"]],
              ["order", "Sort", ["Latest", "Highest loss"]],
            ] as const
          ).map(([k, label, opts]) => (
            <select
              key={k}
              aria-label={label}
              value={filters[k]}
              onChange={(e) => set({ ...filters, [k]: e.target.value })}
            >
              {k !== "order" && (
                <option value={k === "depth" ? "0" : ""}>{label}</option>
              )}
              {opts.map((x) => (
                <option key={x} value={x}>
                  {x}
                  {k === "depth" ? " BB" : ""}
                </option>
              ))}
            </select>
          ))}
          <button
            className="quiet"
            onClick={() => {
              type("");
              set({
                street: "",
                pos: "",
                depth: "0",
                source: "",
                order: "Latest",
              });
            }}
          >
            Reset
          </button>
        </div>
      )}
      {tab !== "All" && rows.length > 0 && (
        <button
          className="retryset"
          disabled={busy}
          onClick={() => practice(rows.slice(0, 5).map((x) => x.id))}
        >
          <RotateCcw size={15} />
          Practice {Math.min(5, rows.length)}{" "}
          {tab === "Saved" ? "saved" : "missed"}{" "}
          {rows.length === 1 ? "decision" : "decisions"}
        </button>
      )}
      {rows.map((r) => (
        <button className="entry" key={r.id} onClick={() => review(r.id)}>
          <div className="mini">
            {r.cards.split(" ").map((c) => (
              <Card key={c} code={c} />
            ))}
          </div>
          <div>
            <b>
              {r.pos} · {r.street}
            </b>
            <small>
              {r.depth} BB{r.imported ? " · Imported" : ""}
              {r.replay ? " · Replay" : ""}
            </small>
          </div>
          <div>
            <b>{r.choice}</b>
            <small>{new Date(r.time).toLocaleDateString()}</small>
          </div>
          <div className="choice">
            <b className={r.accepted ? "good" : "bad"}>
              {r.accepted ? <Check size={15} /> : <X size={15} />}
              {r.accepted ? "On strategy" : "Review"}
            </b>
            <small>{r.loss.toFixed(2)} BB lost</small>
          </div>
          {r.bookmarked ? (
            <Bookmark size={16} fill="currentColor" />
          ) : (
            <ChevronRight size={16} />
          )}
        </button>
      ))}
      {!rows.length && !busy && (
        <p>
          {tab === "Saved"
            ? "Save a decision after you play it to return to it here."
            : "No matching decisions."}
        </p>
      )}
      {busy && <p>Loading…</p>}
      {more && (
        <button disabled={busy} onClick={load}>
          Load older decisions
        </button>
      )}
      {detail && (
        <DecisionDialog
          start={detail}
          close={() => review(undefined)}
          replay={replay}
          changed={update}
        />
      )}
    </section>
  );
}
