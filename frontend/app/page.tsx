"use client";
import { useState, useEffect, FormEvent } from "react";
import {
  ArrowRight,
  ChartNoAxesCombined,
  ChevronRight,
  CircleUserRound,
  Grid3x3,
  History as Clock,
  LogOut,
  RotateCw,
  SlidersHorizontal,
  Spade,
  X,
  Zap,
} from "lucide-react";
import { Artwork, Brand } from "./art";
import { Actions, Table, Feedback, Setup } from "./table";
import { HistoryPage, RangePage, Summary } from "./stats";
import { api, Hand, Settings, Report, History, empty, defaults } from "./model";

export default function App() {
  const [name, user] = useState<string | null>(null);
  const [join, register] = useState(false),
    [busy, lock] = useState(false),
    [error, warn] = useState("");
  const [page, nav] = useState("Trainer"),
    [settings, configure] = useState<Settings>();
  const [hand, table] = useState<Hand>(),
    [report, feedback] = useState<Report>();
  const [history, stats] = useState(empty);
  function fail(e: unknown) {
    warn(e instanceof Error ? e.message : "Something went wrong. Try again.");
  }
  async function run(f: () => Promise<void>) {
    if (busy) return;
    warn("");
    lock(true);
    try {
      await f();
    } catch (e) {
      fail(e);
    } finally {
      lock(false);
    }
  }
  async function refresh() {
    const session = await api<{ user: string }>("session");
    if (session.user) {
      const [{ hand: h }, results] = await Promise.all([
        api<{ hand: Hand }>("hand"),
        api<History>("history"),
      ]);
      stats(results);
      table(h);
    } else {
      stats(empty);
      table(undefined);
    }
    user(session.user);
    feedback(undefined);
    nav("Trainer");
  }
  useEffect(() => {
    run(refresh);
  }, []);
  useEffect(() => {
    const esc = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        configure(undefined);
        warn("");
      }
    };
    document.addEventListener("keydown", esc);
    return () => document.removeEventListener("keydown", esc);
  }, []);
  function login(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const data = new FormData(e.currentTarget);
    const username = String(data.get("username")).trim().toLowerCase(),
      password = String(data.get("password"));
    run(async () => {
      if (join) await api("register", { username, password });
      await api("login", new URLSearchParams({ username, password }));
      await refresh();
    });
  }
  function deal(s: Settings) {
    run(async () => {
      const h = await api<Hand>("deal", s);
      table(h);
      feedback(undefined);
      configure(undefined);
      nav("Trainer");
    });
  }
  function replay(id: number) {
    run(async () => {
      table(await api<Hand>("replay/" + id, {}));
      feedback(undefined);
      nav("Trainer");
    });
  }
  function act(action: string, total = 0) {
    if (!hand) return;
    run(async () => {
      const res = await api<{ hand: Hand; report: Report }>("act", {
        id: hand.id,
        step: hand.step,
        action,
        total,
      });
      table(res.hand);
      feedback(res.report);
      stats(await api<History>("history"));
    });
  }
  const toast = error && (
    <div role="alert" className="toast">
      {error}
      <button aria-label="Dismiss" onClick={() => warn("")}>
        <X size={18} />
      </button>
    </div>
  );
  if (name === null)
    return (
      <div className="loading">
        <Brand />
        {error ? (
          <button onClick={() => run(refresh)}>Reconnect</button>
        ) : (
          "Opening the table…"
        )}
        {toast}
      </div>
    );
  if (!name)
    return (
      <div className="auth">
        {toast}
        <section className="poster">
          <Brand />
          <div className="intro">
            <div className="eyebrow">
              <i />
              NO-LIMIT TEXAS HOLD’EM
            </div>
            <h1>
              Practice every
              <br />
              <em>decision.</em>
            </h1>
            <p>
              Play a hand, study the strategy, and return to the spots that cost
              you chips.
            </p>
          </div>
          <Artwork />
        </section>
        <main className="access">
          <form onSubmit={login}>
            <Brand />
            <div className="eyebrow">
              <i />
              {join ? "NEW PLAYER" : "PLAYER LOGIN"}
            </div>
            <h2>{join ? "Create your account" : "Welcome back"}</h2>
            <p>
              {join
                ? "Save your hands and track your progress."
                : "Sign in to continue your training."}
            </p>
            <label>
              Username
              <input
                name="username"
                placeholder="Your username"
                autoCapitalize="none"
                autoComplete="username"
                minLength={3}
                maxLength={24}
                required
              />
            </label>
            <label>
              Password
              <input
                name="password"
                type="password"
                placeholder={join ? "At least 8 characters" : "Your password"}
                minLength={8}
                autoComplete={join ? "new-password" : "current-password"}
                required
              />
            </label>
            <button className="primary full" disabled={busy}>
              {busy ? "Please wait…" : join ? "Create account" : "Sign in"}
              <ArrowRight size={18} />
            </button>
            <div className="switch">
              {join ? "Already a player?" : "New to RiverLab?"}{" "}
              <button
                type="button"
                className="quiet"
                onClick={() => {
                  register(!join);
                  warn("");
                }}
              >
                {join ? "Sign in" : "Create account"}
              </button>
            </div>
          </form>
        </main>
      </div>
    );
  const current = hand?.settings || defaults;
  const options = (
    <button className="config" onClick={() => configure(current)}>
      <SlidersHorizontal size={16} />
      Table settings
    </button>
  );
  const next = (
    <button className="primary" disabled={busy} onClick={() => deal(current)}>
      <RotateCw size={16} />
      Next {current.mode === "Drill" ? "spot" : "hand"}
    </button>
  );
  return (
    <>
      {toast}
      <div className="top">
        <div className="wrap">
          <Brand />
          <nav>
            {[
              ["Trainer", Spade],
              ["Ranges", Grid3x3],
              ["History", ChartNoAxesCombined],
            ].map(([label, Icon]) => (
              <button
                key={String(label)}
                className={page === label ? "active" : ""}
                onClick={() => nav(String(label))}
              >
                <Icon size={17} />
                {String(label)}
              </button>
            ))}
          </nav>
          <div className="account">
            <CircleUserRound size={19} />
            <span>{name}</span>
            <button
              aria-label="Sign out"
              title="Sign out"
              onClick={() =>
                run(async () => {
                  await api("logout", {});
                  register(false);
                  await refresh();
                })
              }
            >
              <LogOut size={16} />
            </button>
          </div>
        </div>
      </div>
      <main className="wrap content">
        {page === "Ranges" ? (
          <RangePage rows={history.rows} />
        ) : page === "History" ? (
          <HistoryPage history={history} replay={replay} error={fail} />
        ) : !hand ? (
          <div className="lobby">
            <section className="panel hero">
              <div>
                <div className="eyebrow">
                  <i />
                  NO-LIMIT TEXAS HOLD’EM
                </div>
                <h1>Take a seat.</h1>
                <p>
                  Start with a six-player cash game at 100 BB, or set up your
                  own table.
                </p>
                <div className="inline">
                  <button
                    className="primary"
                    disabled={busy}
                    onClick={() => deal(defaults)}
                  >
                    Play a hand <ArrowRight size={18} />
                  </button>
                  {options}
                </div>
              </div>
              <Artwork />
            </section>
            <div className="tiles">
              <button
                onClick={() =>
                  configure({ ...defaults, mode: "Drill", position: "Random" })
                }
              >
                <Zap />
                <div>
                  Single decision<small>Drill a specific spot</small>
                </div>
                <ChevronRight />
              </button>
              <button onClick={() => nav("Ranges")}>
                <Grid3x3 />
                <div>
                  Range explorer<small>Compare all 169 hands</small>
                </div>
                <ChevronRight />
              </button>
              <button onClick={() => nav("History")}>
                <Clock />
                <div>
                  Decision history<small>Review and replay</small>
                </div>
                <ChevronRight />
              </button>
            </div>
            <section className="panel">
              <Summary history={history} />
            </section>
          </div>
        ) : (
          <>
            <div className="heading">
              <div>
                <h1>
                  {current.mode === "Hand" ? "Full hand" : "Single decision"}
                </h1>
                <small>
                  NLHE · {current.players}-max · {current.depth} BB ·{" "}
                  {hand.seats[hand.hero].pos}
                </small>
              </div>
              {options}
            </div>
            <div className="playgrid">
              <div className="panel play">
                <Table key={hand.id} hand={hand} />
                {hand.done ? (
                  <div className="end">
                    <b>{hand.result}</b>
                    {next}
                  </div>
                ) : (
                  <Actions
                    key={hand.id + hand.step}
                    hand={hand}
                    busy={busy}
                    act={act}
                  />
                )}
              </div>
              <aside className="panel coach">
                <header>
                  <h3>
                    <ChartNoAxesCombined size={18} />
                    Decision review
                  </h3>
                  <small>{report ? "Last action" : "Live"}</small>
                </header>
                {report ? (
                  <Feedback report={report} />
                ) : (
                  <div className="placeholder">
                    <Spade size={25} />
                    <b>{hand.done ? "Hand complete" : "Make your decision"}</b>
                    <p>
                      {hand.done
                        ? "Open History to review your saved actions."
                        : "After each move, compare your play with the model’s frequencies and expected values."}
                    </p>
                  </div>
                )}
                <div className="log">
                  <div className="overline">Hand log</div>
                  {hand.log.map((v, i) => (
                    <div key={i}>{v}</div>
                  ))}
                </div>
              </aside>
            </div>
          </>
        )}
      </main>
      {settings && (
        <Setup
          initial={settings}
          close={() => configure(undefined)}
          deal={deal}
          busy={busy}
        />
      )}
    </>
  );
}
