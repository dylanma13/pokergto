import { useRef, useState } from "react";
import { Upload } from "lucide-react";
import { Dialog } from "./dialogs";
import { importHand } from "./library";

export function Importer({ refresh }: { refresh: () => void }) {
  const [open, setOpen] = useState(false),
    [parts, queue] = useState<string[]>([]),
    [busy, lock] = useState(false),
    [done, setDone] = useState(0),
    [status, report] = useState(""),
    [issues, warn] = useState<string[]>([]);
  const stop = useRef(false);
  function reset() {
    warn([]);
    queue([]);
    report("");
    setDone(0);
  }
  function close() {
    reset();
    setOpen(false);
  }
  async function choose(file?: File) {
    reset();
    if (!file) return;
    if (file.size > 5 * 1024 * 1024) {
      warn(["Choose a text file up to 5 MB."]);
      return;
    }
    lock(true);
    try {
      const text = (await file.text()).replace(/\r\n?/g, "\n").trim();
      const hands = text
        .split(/^(?=PokerStars (?:Zoom )?Hand #)/m)
        .map((s) => s.trim())
        .filter((s) => s.startsWith("PokerStars "));
      if (!hands.length)
        warn([
          "No PokerStars hands found. Use the original English .txt export.",
        ]);
      else if (hands.length > 1000)
        warn(["Split this file into groups of up to 1,000 hands."]);
      else queue(hands);
    } catch {
      warn(["Couldn’t read this file. Try a plain text export."]);
    } finally {
      lock(false);
    }
  }
  async function run() {
    stop.current = false;
    lock(true);
    warn([]);
    let added = 0,
      moves = 0,
      duplicates = 0,
      completed = 0;
    const errors: string[] = [];
    try {
      for (const hand of parts) {
        if (stop.current) break;
        report(
          "Analyzing hand " + (completed + 1) + " of " + parts.length + "…",
        );
        try {
          const count = await importHand(hand);
          if (count) {
            added++;
            moves += count;
          } else duplicates++;
        } catch (e) {
          const message =
            e instanceof Error ? e.message : "Couldn’t read hand.";
          const id = hand.match(/#\d{1,24}/)?.[0] || "Hand " + (completed + 1);
          errors.push(id + " · " + message);
          warn([...errors]);
          if (
            /storage|reach the trainer|searches|analysis slots|fetch/i.test(
              message,
            )
          )
            stop.current = true;
        }
        setDone(++completed);
      }
      report(
        (completed < parts.length ? "Stopped. " : "") +
          added +
          " imported · " +
          moves +
          " decisions · " +
          duplicates +
          " duplicates · " +
          errors.length +
          " skipped",
      );
      if (added) refresh();
    } finally {
      lock(false);
    }
  }
  return (
    <>
      <button
        className="download importbtn"
        aria-label="Import hands"
        title="Import hands"
        onClick={() => {
          reset();
          setOpen(true);
        }}
      >
        <Upload size={17} />
        <span>Import hands</span>
      </button>
      {open && (
        <Dialog title="Import hand history" busy={busy} close={close}>
          <div className="body importform">
            <p>
              Choose an English PokerStars .txt file with no-limit Hold’em cash
              hands, standard blinds and a “Dealt to” line.{" "}
              <a download href="/NoLimit-example.txt">
                Download example
              </a>
            </p>
            <input
              type="file"
              aria-label="Hand history file"
              accept=".txt,text/plain"
              disabled={busy}
              onChange={(e) => choose(e.target.files?.[0])}
            />
            <small>
              Up to 1,000 hands or 5 MB. NoLimit sends one hand at a time to the
              running trainer. Grades are saved in this browser with today’s
              date. Names and raw files aren’t saved.
            </small>
            <small>
              Stacks and bets round to 0.1 BB. Grades assume no rake. Replays
              simulate hidden cards and future streets. Imports leave your
              current hand and opponent learning unchanged.
            </small>
            {busy && parts.length > 0 && (
              <progress
                max={parts.length}
                value={done}
                aria-label="Hands processed"
              />
            )}
            {status && <b role="status">{status}</b>}
            {issues.length > 0 && (
              <div className="issues" role="alert">
                {issues.map((item, i) => (
                  <p key={i}>{item}</p>
                ))}
              </div>
            )}
            {busy ? (
              <button
                onClick={() => {
                  stop.current = true;
                  report("Finishing the current hand…");
                }}
              >
                Stop after this hand
              </button>
            ) : done ? (
              <button className="primary" onClick={close}>
                Back to Review
              </button>
            ) : (
              <button
                className="primary"
                disabled={!parts.length}
                onClick={run}
              >
                {parts.length
                  ? "Analyze " +
                    parts.length +
                    (parts.length === 1 ? " hand" : " hands")
                  : "Analyze hands"}
              </button>
            )}
          </div>
        </Dialog>
      )}
    </>
  );
}
