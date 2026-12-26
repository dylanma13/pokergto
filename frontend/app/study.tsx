import { Compare } from "./compare";
import { useState } from "react";
import { Bookmark, NotebookPen, Check, RotateCcw } from "lucide-react";
import * as library from "./library";
import { Entry, Report } from "./model";
import { Feedback } from "./feedback";

export function Study({
  entry,
  report,
  update,
  replay,
}: {
  entry?: Entry;
  report: Report;
  update: (r: Entry) => void;
  replay?: (id: number) => void;
}) {
  const [deep, show] = useState<Report>(),
    [notes, edit] = useState(false),
    [note, write] = useState(entry?.note || ""),
    [busy, lock] = useState(false),
    [error, warn] = useState("");
  async function submit(bookmarked: boolean, value: string, close = false) {
    if (!entry) return;
    lock(true);
    warn("");
    try {
      const saved = await library.annotate(entry.id, bookmarked, value);
      update({ ...entry, ...saved });
      if (close) edit(false);
    } catch (e) {
      warn((e as Error).message);
    } finally {
      lock(false);
    }
  }
  async function analyze() {
    if (!entry) return;
    if (deep) {
      show(undefined);
      return;
    }
    lock(true);
    warn("");
    try {
      show(await library.analyze(entry.id));
    } catch (e) {
      warn((e as Error).message);
    } finally {
      lock(false);
    }
  }
  const alreadyDeep =
    report.analysis?.engine === "All-in enumeration" ||
    report.analysis?.engine === "Shove or fold" ||
    (report.analysis?.iterations || 0) >= 64000 ||
    report.analysis?.iterations === 768;
  return (
    <div className="study">
      {deep && (
        <p className="note">
          Deeper estimate · Your original score is unchanged.
        </p>
      )}
      <Feedback report={deep || report} />
      {entry && (
        <>
          <div className="studytools">
            <button
              className="quiet"
              disabled={busy}
              aria-pressed={entry.bookmarked}
              onClick={() => submit(!entry.bookmarked, entry.note)}
            >
              <Bookmark
                size={16}
                fill={entry.bookmarked ? "currentColor" : "none"}
              />
              {entry.bookmarked ? "Saved" : "Save"}
            </button>
            <button
              className="quiet"
              aria-expanded={notes}
              onClick={() => edit(!notes)}
            >
              <NotebookPen size={16} />
              {entry.note ? "Notes" : "Add note"}
            </button>
            {replay && (
              <button className="quiet" onClick={() => replay(entry.id)}>
                <RotateCcw size={15} />
                Retry
              </button>
            )}
          </div>
          {notes && (
            <div className="notebox">
              <textarea
                value={note}
                maxLength={1200}
                aria-label="Decision note"
                placeholder="What would you do differently?"
                onChange={(e) => write(e.target.value)}
              />
              <button
                disabled={busy}
                onClick={() => submit(entry.bookmarked, note, true)}
              >
                <Check size={15} />
                Save note
              </button>
            </div>
          )}
          {report.analysis?.engine !== "Shove or fold" && (
            <Compare key={entry.id} id={entry.id} report={report} />
          )}
          {!alreadyDeep && (
            <button
              disabled={busy}
              className="moreanalysis quiet"
              onClick={analyze}
            >
              {busy
                ? "Working…"
                : deep
                  ? "Show original grade"
                  : "Run deeper analysis"}
            </button>
          )}
        </>
      )}
      {error && <p role="alert">{error}</p>}
    </div>
  );
}
