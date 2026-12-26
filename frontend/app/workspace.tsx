import {
  Timer,
  SlidersHorizontal,
  Grid3x3,
  HardDrive,
  Download,
  Trash2,
  CircleHelp,
} from "lucide-react";
import { Brand } from "./art";
import { friendly, Settings, shoveSpot, History } from "./model";
import * as library from "./library";
export type Popup = "settings" | "range" | "help" | "storage";
type Controls = { busy: boolean; dialog: (p: Popup) => void };

export function Header({
  busy,
  dialog,
  page,
  move,
}: Controls & { page: string; move: (page: string) => void }) {
  return (
    <header className="mast">
      <div className="wrap">
        <Brand />
        <nav>
          {["Practice", "Review"].map((n) => (
            <button
              key={n}
              disabled={busy}
              aria-current={page === n ? "page" : undefined}
              onClick={() => move(n)}
            >
              {n}
            </button>
          ))}
        </nav>
        <div className="tools">
          <button
            className="quiet"
            aria-label="Range chart"
            title="Range chart"
            onClick={() => dialog("range")}
          >
            <Grid3x3 size={17} />
            <span>Range chart</span>
          </button>
          <button
            className="quiet"
            aria-label="Help"
            title="Help"
            onClick={() => dialog("help")}
          >
            <CircleHelp size={19} />
          </button>
          <button
            className="quiet"
            aria-label="Browser data"
            title="Browser data"
            onClick={() => dialog("storage")}
          >
            <HardDrive size={19} />
          </button>
        </div>
      </div>
    </header>
  );
}

export function PracticeToolbar({
  busy,
  current,
  hero,
  dialog,
  timed,
  timer,
  switching,
}: Controls & {
  current: Settings;
  hero: string;
  timed: boolean;
  timer: (on: boolean) => void;
  switching: (drills: boolean) => void;
}) {
  const isDrill = current.mode === "Drill";
  return (
    <div className="toolbar">
      <div className="segmented">
        <button
          disabled={busy}
          aria-pressed={isDrill}
          className={isDrill ? "on" : ""}
          onClick={() => !isDrill && switching(true)}
        >
          {current.spot === shoveSpot ? "Shove or fold" : "Quick drill"}
        </button>
        <button
          disabled={busy}
          aria-pressed={!isDrill}
          className={!isDrill ? "on" : ""}
          onClick={() => isDrill && switching(false)}
        >
          Full hand
        </button>
      </div>
      <span className="setuptext">
        {current.players === 2 ? "Heads-up" : current.players + "-max"} ·{" "}
        {current.depth} BB · {friendly[hero] || hero}
        {current.position === "Random" ? "" : " (fixed)"}
        {current.exploit ? " · By style" : ""}
        {current.deep ? " · Deep" : ""}
      </span>
      <div className="inline">
        <button
          className="timerpref quiet"
          title="20 second timer"
          aria-label="Decision timer"
          aria-pressed={timed}
          onClick={() => {
            localStorage.setItem("nolimit.timer", String(!timed));
            timer(!timed);
          }}
        >
          <Timer size={18} />
          <span>20s</span>
        </button>
        <button
          className="config"
          disabled={busy}
          onClick={() => dialog("settings")}
        >
          <SlidersHorizontal size={16} />
          Setup
        </button>
      </div>
    </div>
  );
}

export function BrowserData({
  summary,
  busy,
  run,
}: {
  summary: History["summary"];
  busy: boolean;
  run: (work: () => Promise<void>) => void;
}) {
  return (
    <div className="body storagebody">
      <h3>
        {summary.total} {summary.total === 1 ? "decision" : "decisions"} ·{" "}
        {summary.hands} {summary.hands === 1 ? "hand" : "hands"}
      </h3>
      <p>
        Hands, notes, setups and opponent learning stay in this browser at this
        address. Anyone using this browser profile can see them.
      </p>
      <p>
        Clearing site data or closing a private window removes your progress. A
        CSV saves a copy of your decisions and notes for a spreadsheet.
      </p>
      <button
        disabled={busy || !summary.total}
        onClick={() => run(library.exportCsv)}
      >
        <Download size={16} />
        Export decisions (.csv)
      </button>
      <button
        disabled={busy}
        className="quiet erase"
        onClick={() => {
          if (
            window.confirm(
              "Erase all hands, notes, setups and learned tendencies in this browser? This can’t be undone.",
            )
          )
            run(async () => {
              await library.clear();
              window.location.reload();
            });
        }}
      >
        <Trash2 size={16} />
        Clear practice data
      </button>
    </div>
  );
}
