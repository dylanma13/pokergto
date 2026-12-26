import { nextReview, shouldReview, ReviewSchedule } from "./review-schedule";
import {
  api,
  drill,
  Decision,
  Entry,
  Hand,
  History,
  Insights,
  Report,
  Result,
  SavedTable,
  Settings,
} from "./model";

type Context = {
  players: number;
  live: number;
  style: string;
  spot: string;
  mode: string;
  focus: string;
  uncertain: boolean;
  replay: boolean;
  exploit: boolean;
  raises: number;
  flopCbetOpportunity: boolean;
  showdown: boolean;
  preflopInitiator: boolean;
  opponentDepth: number;
  tolerance: number;
};
type State = Result & {
  entry?: Row;
  retryOf?: number;
  token: string;
  progress: string;
  learning: Insights["learning"];
  group: string;
  context?: Context;
};
export type Row = Entry & {
  action: string;
  context: Context;
  retryOf?: number;
  review?: ReviewSchedule;
};
type Snapshot = {
  token: string;
  hand: Hand;
  action: string;
  total: number;
  report: Report;
};
const stores = ["current", "rows", "snapshots", "setups"];
let connection: Promise<IDBDatabase> | undefined;
function open() {
  if (!connection)
    connection = new Promise<IDBDatabase>((resolve, reject) => {
      const request = indexedDB.open("nolimit-practice", 1);
      request.onupgradeneeded = () => {
        const db = request.result;
        db.createObjectStore("current");
        db.createObjectStore("rows", {
          keyPath: "id",
          autoIncrement: true,
        }).createIndex("hand", "handId");
        db.createObjectStore("snapshots");
        db.createObjectStore("setups", { keyPath: "title" });
      };
      request.onsuccess = () => resolve(request.result);
      request.onerror = () =>
        reject(
          new Error("Enable site storage in this browser to save your hands."),
        );
    }).catch((e) => {
      connection = undefined;
      throw e;
    });
  return connection;
}
function read<T>(request: IDBRequest): Promise<T> {
  return new Promise((resolve, reject) => {
    request.onsuccess = () => resolve(request.result);
    request.onerror = () => reject(request.error);
  });
}
async function transaction<T>(
  names: string[],
  fn: (tx: IDBTransaction) => Promise<T>,
  write = false,
): Promise<T> {
  const tx = (await open()).transaction(
    names,
    write ? "readwrite" : "readonly",
  );
  const done = new Promise<void>((resolve, reject) => {
    tx.oncomplete = () => resolve();
    tx.onabort = () =>
      reject(tx.error || new Error("Couldn’t save in this browser."));
  });
  try {
    const [value] = await Promise.all([fn(tx), done]);
    return value;
  } catch (e) {
    try {
      tx.abort();
    } catch {
      /* already closed */
    }
    if (e instanceof DOMException && e.name === "QuotaExceededError")
      throw new Error(
        "Browser storage is full. Export your history and free some space.",
      );
    throw e;
  }
}
function state(tx: IDBTransaction) {
  return read<State | undefined>(tx.objectStore("current").get(1));
}
const current = () => transaction(["current"], state);
const stale = () =>
  new Error("Another tab changed this hand. Refresh to resume.");

async function commit(
  previous: State | undefined,
  next: State,
  move?: { action: string; total: number },
) {
  return transaction(
    ["current", "rows", "snapshots"],
    async (tx) => {
      const saved = await state(tx);
      if (saved?.token !== previous?.token) throw stale();
      if (move && previous && next.report && next.context) {
        const { hand, token } = previous,
          hero = hand.seats[hand.hero],
          report = next.report;
        const row: Omit<Row, "id"> = {
          time: Date.now(),
          handId: hand.id,
          street: hand.street,
          pos: hero.pos,
          depth: hand.settings.depth,
          cards: hero.cards.join(" "),
          group: next.group,
          action: move.action,
          choice: report.chosen,
          accepted: report.accepted,
          loss: report.loss,
          equity: report.equity,
          bookmarked: false,
          note: "",
          replay: next.context.replay,
          context: next.context,
        };
        const rows = tx.objectStore("rows");
        if (previous.retryOf && next.context.replay) {
          const original = await read<Row | undefined>(
            rows.get(previous.retryOf),
          );
          if (original && shouldReview(original)) {
            row.retryOf = original.id;
            if (!report.analysis?.uncertain)
              rows.put({
                ...original,
                review: nextReview(original, report.accepted, row.time),
              });
          }
        }
        const id = await read<number>(rows.add(row));
        tx.objectStore("snapshots").put(
          { hand, token, ...move, report } satisfies Snapshot,
          id,
        );
        next.decisionId = id;
        next.entry = { ...row, id };
      }
      tx.objectStore("current").put({ ...next, entry: undefined }, 1);
      return next;
    },
    true,
  );
}
async function start(settings: Settings, previous?: State) {
  return commit(
    previous,
    await api<State>("deal", { settings, progress: previous?.progress }),
  );
}
export async function resume() {
  const prior = await current();
  if (prior) return prior;
  try {
    return await start(drill);
  } catch (e) {
    const existing = await current();
    if (existing) return existing;
    throw e;
  }
}
export async function deal(settings: Settings) {
  return (await start(settings, await current())).hand;
}
export async function act(hand: Hand, action: string, total: number) {
  const prior = await current();
  if (!prior || prior.hand.id !== hand.id || prior.hand.step !== hand.step)
    throw stale();
  const next = await api<State>("act", {
    id: hand.id,
    step: hand.step,
    action,
    total,
    token: prior.token,
    progress: prior.progress,
  });
  return commit(prior, next, { action, total });
}
async function snapshot(id: number) {
  const s = await transaction(["snapshots"], (tx) =>
    read<Snapshot>(tx.objectStore("snapshots").get(id)),
  );
  if (!s) throw new Error("This decision was removed. Refresh to resume.");
  return s;
}
export async function decision(id: number): Promise<Decision> {
  const { hand, report } = await snapshot(id);
  const timeline = await transaction(["rows"], (tx) =>
    read<Row[]>(tx.objectStore("rows").index("hand").getAll(hand.id)),
  );
  return { hand, report, timeline };
}
export async function replay(id: number, single: boolean) {
  const [previous, s] = await Promise.all([current(), snapshot(id)]);
  const result = await api<State>("replay", {
    token: s.token,
    progress: previous?.progress,
    single,
  });
  const row = await transaction(["rows"], (tx) =>
    read<Row | undefined>(tx.objectStore("rows").get(id)),
  );
  result.retryOf = row?.retryOf ?? id;
  return (await commit(previous, result)).hand;
}
async function savedMove(id: number) {
  const { token, hand, action, total } = await snapshot(id);
  return { token, id: hand.id, step: hand.step, action, total };
}
export async function analyze(id: number) {
  return api<Report>("analyze", await savedMove(id));
}
export async function compare(id: number, opponent: string) {
  return api<Report>("compare", { move: await savedMove(id), opponent });
}
export async function annotate(id: number, bookmarked: boolean, note: string) {
  return transaction(
    ["rows"],
    async (tx) => {
      const rows = tx.objectStore("rows"),
        entry = await read<Row>(rows.get(id));
      if (!entry) throw stale();
      const changed = { ...entry, bookmarked, note: note.trim() };
      rows.put(changed);
      return changed;
    },
    true,
  );
}
export async function setups(title?: string, settings?: Settings) {
  const name = title?.trim();
  if (title !== undefined && (!name || name.length > 48))
    throw new Error("Use a setup name with 1–48 characters.");
  const config = settings
    ? await api<Settings>("validate", settings)
    : undefined;
  return transaction(
    ["setups"],
    async (tx) => {
      const tables = tx.objectStore("setups");
      if (name) {
        if (config) tables.put({ title: name, config });
        else tables.delete(name);
      }
      return read<SavedTable[]>(tables.getAll());
    },
    !!name,
  );
}
export async function clear() {
  await transaction(
    stores,
    async (tx) => {
      for (const store of stores) tx.objectStore(store).clear();
    },
    true,
  );
  localStorage.removeItem("nolimit.timer");
  localStorage.removeItem("nolimit.coaching");
  localStorage.removeItem("nolimit.deck");
  sessionStorage.removeItem("nolimit.practice");
  sessionStorage.removeItem("nolimit.read");
}
export async function dataset() {
  return transaction(["current", "rows"], async (tx) => {
    const [saved, rows] = await Promise.all([
      state(tx),
      read<Row[]>(tx.objectStore("rows").getAll()),
    ]);
    if (!saved) throw stale();
    return { rows, learning: saved.learning };
  });
}
async function allRows() {
  return transaction(["rows"], (tx) =>
    read<Row[]>(tx.objectStore("rows").getAll()),
  );
}
export async function history(filter?: string): Promise<History> {
  const all = (await allRows()).reverse();
  const summary = {
    total: all.length,
    hands: new Set(all.map((r) => r.handId)).size,
    correct: all.filter((r) => r.accepted).length,
    loss: all.reduce((v, r) => v + r.loss, 0),
  };
  if (!filter) return { summary, rows: all.slice(0, 5000) };
  const params = new URLSearchParams(filter),
    get = (k: string) => params.get(k) || "";
  const search = get("query").trim().toLowerCase(),
    offset = Number(get("offset"));
  const rows = all.filter(
    (r) =>
      (!get("source") || (get("source") === "Imported") === !!r.imported) &&
      (get("saved") !== "true" || r.bookmarked) &&
      (get("mistakes") !== "true" || !r.accepted) &&
      (!get("street") || r.street === get("street")) &&
      (!get("pos") || r.pos === get("pos")) &&
      (!Number(get("depth")) || r.depth === Number(get("depth"))) &&
      [r.handId, r.note, r.cards, r.group, r.choice, r.pos].some((x) =>
        x.toLowerCase().includes(search),
      ),
  );
  if (get("worst") === "true") rows.sort((a, b) => b.loss - a.loss);
  return { summary, rows: rows.slice(offset, offset + 100) };
}
export async function exportCsv() {
  const rows = await allRows();
  const fields = [
    "Date (UTC)",
    "Hand ID",
    "Street",
    "Position",
    "Depth (BB)",
    "Cards",
    "Group",
    "Move",
    "Accepted",
    "EV loss (BB)",
    "Equity",
    "Replay",
    "Saved",
    "Note",
  ];
  const quote = (value: unknown) => {
    const s = String(value);
    return (
      '"' + (/^\s*[=+@-]/.test(s) ? "'" : "") + s.replaceAll('"', '""') + '"'
    );
  };
  const lines = [
    fields,
    ...rows.map((r) => [
      new Date(r.time).toISOString(),
      r.handId,
      r.street,
      r.pos,
      r.depth,
      r.cards,
      r.group,
      r.choice,
      r.accepted,
      r.loss,
      r.equity,
      r.replay,
      r.bookmarked,
      r.note,
    ]),
  ];
  const url = URL.createObjectURL(
    new Blob([lines.map((line) => line.map(quote).join(",")).join("\r\n")], {
      type: "text/csv;charset=utf-8",
    }),
  );
  const a = document.createElement("a");
  a.href = url;
  a.download = "NoLimit-decisions.csv";
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 30000);
}

type ImportResult = {
  id: string;
  depth: number;
  decisions: (Snapshot & { context: Context; group: string })[];
};

export async function importHand(text: string) {
  const number = /^PokerStars (?:Zoom )?Hand #(\d+):/.exec(text)?.[1];
  if (!number) throw new Error("Expected a PokerStars hand number.");
  const id = "ps:" + number;
  const exists = (tx: IDBTransaction) =>
    read<IDBValidKey | undefined>(
      tx.objectStore("rows").index("hand").getKey(id),
    );
  if (await transaction(["rows"], exists)) return 0;
  const result = await api<ImportResult>("import", { text });
  if (result.id !== id || !result.decisions.length)
    throw new Error("Unexpected hand data.");
  // Recheck inside the write transaction in case another tab imported this hand.
  return transaction(
    ["rows", "snapshots"],
    async (tx) => {
      if (await exists(tx)) return 0;
      const time = Date.now();
      for (const {
        hand,
        token,
        action,
        total,
        report,
        group,
        context,
      } of result.decisions) {
        const hero = hand.seats[hand.hero];
        const row: Omit<Row, "id"> = {
          time,
          handId: id,
          imported: true,
          street: hand.street,
          pos: hero.pos,
          depth: result.depth,
          cards: hero.cards.join(" "),
          group,
          action,
          choice: report.chosen,
          accepted: report.accepted,
          loss: report.loss,
          equity: report.equity,
          bookmarked: false,
          note: "",
          replay: false,
          context,
        };
        const key = await read<number>(tx.objectStore("rows").add(row));
        await read(
          tx
            .objectStore("snapshots")
            .add(
              { hand, token, action, total, report } satisfies Snapshot,
              key,
            ),
        );
      }
      return result.decisions.length;
    },
    true,
  );
}

export type Matchup = {
  opponent: string[];
  wins: number;
  ties: number;
  losses: number;
  next: { card: string; equity: number }[];
};

export async function matchup(id: number, opponent: string) {
  return api<Matchup>("matchup", { move: await savedMove(id), opponent });
}
