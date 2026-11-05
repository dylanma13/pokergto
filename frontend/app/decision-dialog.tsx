import { useEffect, useState } from "react";
import { RotateCcw } from "lucide-react";
import { Table } from "./table";
import { Study } from "./study";
import { Dialog } from "./dialogs";
import { decision } from "./library";
import type { Decision, Entry } from "./model";

export function DecisionDialog({
  start,
  close,
  replay,
  changed,
}: {
  start: number;
  close: () => void;
  replay: (id: number) => void;
  changed: (entry: Entry) => void;
}) {
  const [id, review] = useState(start);
  const [detail, show] = useState<Decision & { id: number }>();
  const [error, warn] = useState("");
  useEffect(() => {
    let live = true;
    decision(id)
      .then((value) => {
        if (live) show({ ...value, id });
      })
      .catch((e) => {
        if (live) warn(e.message);
      });
    return () => {
      live = false;
    };
  }, [id]);
  function update(entry: Entry) {
    show(
      (old) =>
        old && {
          ...old,
          timeline: old.timeline.map((r) => (r.id === entry.id ? entry : r)),
        },
    );
    changed(entry);
  }
  return (
    <Dialog wide title="Decision review" close={close}>
      {error ? (
        <p className="body" role="alert">
          {error}
        </p>
      ) : !detail ? (
        <p className="body">Opening hand…</p>
      ) : (
        <div className="body">
          {detail.hand.id.startsWith("ps:") && (
            <p className="importinfo">
              PokerStars #{detail.hand.id.slice(3)} · Only cards known at this
              decision are shown. Replays use simulated opponents and runouts.
            </p>
          )}
          {detail.timeline.length > 1 && (
            <div className="timeline">
              {detail.timeline.map((x, i) => (
                <button
                  key={x.id}
                  aria-pressed={detail.id === x.id}
                  onClick={() => review(x.id)}
                >
                  {i + 1}. {x.street} · {x.choice}
                </button>
              ))}
            </div>
          )}
          <div className="playgrid">
            <div>
              <Table key={detail.id} review hand={detail.hand} />
              <details>
                <summary>Hand log</summary>
                {detail.hand.log.map((x, i) => (
                  <p key={i}>{x}</p>
                ))}
              </details>
            </div>
            <aside>
              <button
                className="primary full"
                onClick={() => {
                  close();
                  replay(detail.id);
                }}
              >
                <RotateCcw size={16} />
                Replay spot
              </button>
              <Study
                key={detail.id}
                report={detail.report}
                entry={detail.timeline.find((x) => x.id === detail.id)}
                update={update}
              />
            </aside>
          </div>
        </div>
      )}
    </Dialog>
  );
}
