"use client";
import { useState, useEffect, useRef } from "react";
import { ArrowRight, X, LoaderCircle, Shuffle } from "lucide-react";
import { Brand } from "./art";
import { BrowserData, Header, PracticeToolbar, Popup } from "./workspace";

import { Table } from "./table";
import { Actions } from "./actions";
import { Help } from "./help";
import { Dialog } from "./dialogs";
import { Setup } from "./setup";
import { DecisionDialog } from "./decision-dialog";
import { Study } from "./study";
import { RangePage } from "./ranges";
import { Dashboard } from "./insights";
import { HistoryList } from "./stats";
import {
  Hand,
  Settings,
  Report,
  Entry,
  empty,
  regularTable,
  pct,
} from "./model";

import * as library from "./library";

type SetState = {
  target: number;
  completed: number;
  hits: number;
  loss: number;
  hand: string;
  ids?: number[];
};
const delayCoaching = (hand: Hand) =>
  !hand.done &&
  hand.settings.mode === "Hand" &&
  localStorage.getItem("nolimit.coaching") === "end";

const errorText = (e: unknown) =>
  e instanceof Error ? e.message : "Please try again.";
export default function App() {
  const [busy, lock] = useState(false),
    [error, warn] = useState("");
  const [reviewing, review] = useState<number>();
  const [page, nav] = useState("Practice"),
    [popup, open] = useState<Popup>();
  const [hand, table] = useState<Hand>(),
    [report, feedback] = useState<Report>(),
    [before, snapshot] = useState<Hand>(),
    [decision, identify] = useState<number>();
  const [history, stats] = useState(empty),
    [block, setBlock] = useState<SetState>(),
    [timed, timer] = useState(false),
    [analyzing, solve] = useState(false);
  const running = useRef(false);
  function remember(value?: SetState) {
    setBlock(value);

    if (value)
      sessionStorage.setItem("nolimit.practice", JSON.stringify(value));
    else sessionStorage.removeItem("nolimit.practice");
  }
  function fail(e: unknown) {
    warn(errorText(e));
  }
  async function run(fn: () => Promise<void>) {
    if (running.current) return;
    running.current = true;
    lock(true);
    warn("");
    try {
      await fn();
    } catch (e) {
      fail(e);
    } finally {
      lock(false);
      running.current = false;
    }
  }
  function move(next: string) {
    open(undefined);
    nav(next);
    warn("");
    window.scrollTo(0, 0);
  }
  function show(h: Hand) {
    table(h);
    feedback(undefined);
    snapshot(undefined);
    identify(undefined);
    move("Practice");
  }
  async function refresh() {
    const state = await library.resume(),
      h = state.hand;
    const results = await library.history();
    stats(results);
    show(h);
    if (
      state.report &&
      !delayCoaching(h) &&
      state.decisionId &&
      (h.done ||
        sessionStorage.getItem("nolimit.read") !== String(state.decisionId))
    ) {
      const prev = await library.decision(state.decisionId);
      feedback(state.report);
      identify(state.decisionId);
      snapshot(prev.hand);
    }
    const saved = sessionStorage.getItem("nolimit.practice");
    if (saved) {
      try {
        const old = JSON.parse(saved) as SetState;
        if (old.hand === h.id) setBlock(old);
      } catch {
        sessionStorage.removeItem("nolimit.practice");
      }
    }
    timer(localStorage.getItem("nolimit.timer") === "true");
  }
  useEffect(() => {
    document.documentElement.dataset.deck =
      localStorage.getItem("nolimit.deck") || "classic";
    run(refresh);
  }, []);
  function deal(s: Settings, count = 0, ongoing = false) {
    run(async () => {
      const h = await library.deal(s);
      show(h);
      remember(
        ongoing && block
          ? { ...block, hand: h.id }
          : count
            ? { target: count, completed: 0, hits: 0, loss: 0, hand: h.id }
            : undefined,
      );
    });
  }
  function replay(id: number, ids?: number[], ongoing = false) {
    run(async () => {
      const h = await library.replay(id, !!ids);
      show(h);
      remember(
        ongoing && block
          ? { ...block, hand: h.id }
          : ids
            ? {
                target: ids.length,
                ids,
                completed: 0,
                hits: 0,
                loss: 0,
                hand: h.id,
              }
            : undefined,
      );
    });
  }
  function act(action: string, total = 0) {
    if (!hand) return;
    run(async () => {
      solve(true);
      try {
        const res = await library.act(hand, action, total);
        table(res.hand);
        if (delayCoaching(res.hand)) {
          feedback(undefined);
          identify(undefined);
          snapshot(undefined);
        } else {
          feedback(res.report);
          identify(res.decisionId);
          snapshot(hand);
        }
        if (block && res.report)
          remember({
            ...block,
            completed: block.completed + 1,
            hits: block.hits + Number(res.report.accepted),
            loss: block.loss + res.report.loss,
          });
        const entry = res.entry;
        // Grading has just committed this row. Keep the hot path independent
        // of the length of the history on disk.
        if (entry)
          stats(({ summary, rows }) => ({
            summary: {
              total: summary.total + 1,
              hands: summary.hands + Number(rows[0]?.handId !== entry.handId),
              correct: summary.correct + Number(entry.accepted),
              loss: summary.loss + entry.loss,
            },
            rows: [entry, ...rows.slice(0, 4999)],
          }));
      } finally {
        solve(false);
      }
    });
  }
  function update(r: Entry) {
    stats((h) => ({ ...h, rows: h.rows.map((x) => (x.id === r.id ? r : x)) }));
  }
  function dialog(p?: Popup) {
    if (running.current) return;
    warn("");
    open(p);
  }
  const alert = error && (
    <div role="alert" className="toast">
      {error}
      <button className="quiet" aria-label="Dismiss" onClick={() => warn("")}>
        <X size={18} />
      </button>
    </div>
  );
  if (!hand)
    return (
      <div className="loading">
        <Brand />
        {error ? (
          <button onClick={() => run(refresh)}>Reconnect</button>
        ) : (
          <div className="inline" role="status">
            <LoaderCircle size={18} className="spin" />
            Preparing your table…
          </div>
        )}
        {alert}
      </div>
    );
  const current = hand.settings,
    isDrill = current.mode === "Drill",
    finished = block && block.completed >= block.target;
  const next = () => {
    if (!hand.done) {
      sessionStorage.setItem("nolimit.read", String(decision));
      window.scrollTo(0, 0);
      feedback(undefined);
      snapshot(undefined);
      identify(undefined);
    } else if (finished) {
      remember();
      move("Review");
    } else if (block?.ids) {
      replay(block.ids[block.completed], block.ids, true);
    } else deal(current, 0, !!block);
  };
  const shown = report && before && (!hand.done || isDrill) ? before : hand;
  const hero = shown.seats[shown.hero];
  const switching = (drills: boolean) => {
    if (
      !isDrill &&
      !hand.done &&
      hand.step > 0 &&
      !window.confirm(
        "Leave this hand and start a drill? Your graded decisions will stay in Review.",
      )
    )
      return;
    deal({
      ...regularTable(current),
      mode: drills ? "Drill" : "Hand",
      hole: "",
      board: "",
      street: "Random",
      spot: "Random",
      potBefore: 0,
      facingSize: 0,
    });
  };
  const moves =
    hand.done && !isDrill
      ? history.rows.filter((r) => r.handId === hand.id).reverse()
      : [];
  const row = history.rows.find((x) => x.id === decision);
  return (
    <>
      {!popup && alert}
      <Header page={page} busy={busy} move={move} dialog={dialog} />
      <main className="wrap content">
        {page === "Review" ? (
          <div className="reviewpage">
            <Dashboard
              review={(ids) => replay(ids[0], ids)}
              imported={() => library.history().then(stats).catch(fail)}
              start={deal}
              replay={(id) => replay(id)}
            />
            {!!history.summary.total && (
              <HistoryList
                key={history.summary.total}
                replay={(id) => replay(id)}
                changed={update}
                error={fail}
                practice={(ids) => replay(ids[0], ids)}
              />
            )}
          </div>
        ) : (
          <>
            <h1 className="sr-only">
              Practice · {isDrill ? "Quick drill" : "Full hand"} ·{" "}
              {shown.street}
            </h1>
            <PracticeToolbar
              busy={busy}
              current={current}
              hero={hero.pos}
              timed={timed}
              timer={timer}
              switching={switching}
              dialog={dialog}
            />
            {block && (
              <div className="setprogress">
                <b>
                  {finished ? "Set complete" : "Set"} · {block.completed}/
                  {block.target}
                </b>
                <div className="track">
                  <i style={{ width: pct(block.completed / block.target) }} />
                </div>
                <small>
                  {block.hits} correct · {block.loss.toFixed(2)} BB lost
                </small>
                <button
                  className="quiet"
                  aria-label="End set"
                  onClick={() => remember()}
                >
                  <X size={16} />
                </button>
              </div>
            )}
            <div className="playgrid game">
              <div className="surface">
                <Table key={shown.id} hand={shown} review={!!report} />
                <div className="under">
                  <details className="log">
                    <summary>Hand log</summary>
                    {shown.log.map((s, i) => (
                      <div key={i}>{s}</div>
                    ))}
                  </details>
                  {!block && (
                    <button
                      disabled={busy}
                      className="quiet"
                      onClick={() => {
                        if (
                          isDrill ||
                          hand.done ||
                          window.confirm("Leave this hand and deal another?")
                        )
                          deal({
                            ...regularTable(current),
                            hole: "",
                            board: "",
                            position: "Random",
                            seats: {},
                            allLive: false,
                            street: "Random",
                            spot: "Random",
                            potBefore: 0,
                            facingSize: 0,
                            mode: "Drill",
                          });
                      }}
                    >
                      <Shuffle size={15} />
                      Random spot
                    </button>
                  )}
                </div>
              </div>
              <aside className="actionbox">
                {report || hand.done ? (
                  <div className="after">
                    {!isDrill && hand.done && (
                      <div className="outcome">
                        {hand.result}
                        {report && before && (
                          <small>
                            Reviewing your {before.street.toLowerCase()}{" "}
                            decision
                          </small>
                        )}
                      </div>
                    )}
                    {finished && (
                      <div className="outcome">
                        {block.hits} of {block.target} correct ·{" "}
                        {block.loss.toFixed(2)} BB lost
                      </div>
                    )}
                    <button
                      className="primary full"
                      disabled={busy}
                      onClick={next}
                    >
                      {!hand.done
                        ? "Continue hand"
                        : finished
                          ? "Review results"
                          : isDrill
                            ? "Next drill"
                            : "Next hand"}
                      <ArrowRight size={17} />
                    </button>
                    {moves.length > 1 && (
                      <button
                        className="full recap"
                        onClick={() => review(moves[0].id)}
                      >
                        Review all {moves.length} moves ·{" "}
                        {moves.filter((m) => m.accepted).length} correct
                      </button>
                    )}
                    {report && (
                      <Study
                        key={decision}
                        report={report}
                        entry={row}
                        update={update}
                        replay={
                          isDrill && !block ? (id) => replay(id) : undefined
                        }
                      />
                    )}
                  </div>
                ) : (
                  <Actions
                    key={hand.id + ":" + hand.step}
                    hand={hand}
                    act={act}
                    timed={timed}
                    busy={busy}
                    paused={!!popup}
                  />
                )}
                {analyzing && (
                  <div role="status" className="working">
                    <LoaderCircle className="spin" size={18} />
                    {current.deep
                      ? "Running deep analysis…"
                      : "Checking your move…"}
                  </div>
                )}
              </aside>
            </div>
            <div className="footnote">
              No-limit Texas Hold’em <span>Practice chips only</span>
            </div>
          </>
        )}
      </main>
      {reviewing && (
        <DecisionDialog
          start={reviewing}
          close={() => review(undefined)}
          replay={(id) => replay(id)}
          changed={update}
        />
      )}
      {popup && (
        <Dialog
          title={
            {
              settings: "Table setup",
              help: "How to play",
              range: "Range chart",
              storage: "Browser data",
            }[popup]
          }
          wide={popup === "range"}
          busy={busy}
          close={() => dialog()}
        >
          {alert}
          {popup === "settings" ? (
            <Setup initial={current} busy={busy} deal={deal} />
          ) : popup === "help" ? (
            <Help />
          ) : popup === "range" ? (
            <div className="body">
              <RangePage
                rows={history.rows}
                start={deal}
                initial={{
                  players: current.players,
                  position: hero.pos,
                  depth: current.depth,
                  spot:
                    shown.street === "Preflop" && current.spot !== "Random"
                      ? current.spot
                      : "Unopened",
                }}
              />
            </div>
          ) : (
            <BrowserData summary={history.summary} busy={busy} run={run} />
          )}
        </Dialog>
      )}
    </>
  );
}
