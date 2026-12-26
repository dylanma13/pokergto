import { useState } from "react";
import { pct, Segment } from "./model";

export function Trend({ points }: { points: Segment[] }) {
  const [loss, toggle] = useState(false),
    [hover, point] = useState<number | null>(null);
  const series = points.map((x) =>
    loss ? x.loss / x.count : x.hits / x.count,
  );
  const ceiling = loss ? Math.max(0.1, ...series) * 1.08 : 1;
  const x = (i: number) =>
    series.length > 1 ? (i * 660) / (series.length - 1) : 330;
  const y = (v: number) => 145 - (v / ceiling) * 135;
  const line = series.map((v, i) => x(i) + "," + y(v)).join(" ");
  const end = series.length - 1;
  const active = Math.min(hover ?? end, end);
  const format = (x: number) => (loss ? x.toFixed(2) + " BB" : pct(x));
  const item = points[active];
  const date = new Date(item.end).toLocaleDateString();
  const metric = loss ? "Mean EV loss" : "Accuracy";
  return (
    <section className="panel graph">
      <header>
        <h3>Decision trend</h3>
        <div className="segmented">
          <button
            aria-pressed={!loss}
            className={!loss ? "on" : ""}
            onClick={() => toggle(false)}
          >
            Accuracy
          </button>
          <button
            aria-pressed={loss}
            className={loss ? "on" : ""}
            onClick={() => toggle(true)}
          >
            EV loss
          </button>
        </div>
      </header>
      <div className="trendread">
        <strong>{format(series[active])}</strong>
        <small>
          {loss ? "per decision · " : ""} {item.count} decision
          {item.count !== 1 ? "s" : ""} · {date}
        </small>
      </div>
      {end > 0 && (
        <input
          type="range"
          className="sr-only trend-picker"
          aria-label="Decision interval"
          aria-valuetext={`${active + 1} of ${series.length}, ${date}, ${metric} ${format(series[active])}`}
          min={1}
          max={series.length}
          value={active + 1}
          onChange={(event) => point(event.target.valueAsNumber - 1)}
        />
      )}
      <svg
        viewBox="-10 0 680 165"
        aria-hidden="true"
        className="trendchart"
        onMouseLeave={() => point(null)}
      >
        <defs>
          <linearGradient id="fade" x1="0" y1="0" x2="0" y2="1">
            <stop stopColor="currentColor" stopOpacity=".32" />
            <stop offset="1" stopColor="currentColor" stopOpacity="0" />
          </linearGradient>
        </defs>
        {[0, 0.25, 0.5, 0.75, 1].map((v) => (
          <line
            key={v}
            x1={0}
            x2={660}
            y1={y(v * ceiling)}
            y2={y(v * ceiling)}
            stroke="#444348"
            strokeDasharray="4 5"
          />
        ))}
        <polygon points={"0,145 " + line + " 660,145"} fill="url(#fade)" />
        <polyline
          points={line}
          stroke="currentColor"
          fill="none"
          strokeWidth="3"
          strokeLinejoin="round"
        />
        {series.map((v, i) => (
          <g key={i}>
            <circle
              cx={x(i)}
              cy={y(v)}
              r={active === i ? 6 : 3}
              fill="#19191b"
              stroke="currentColor"
              strokeWidth="3"
            />
            <rect
              fill="transparent"
              x={x(i) - 330 / Math.max(1, end)}
              y="0"
              width={660 / Math.max(1, end)}
              height="160"
              onMouseMove={() => point(i)}
              onClick={() => point(i)}
            />
          </g>
        ))}
      </svg>
      <div className="graphfoot">
        <small>Oldest</small>
        <small>
          {loss ? "Mean loss in BB" : "Accepted decisions"} · {points.length}{" "}
          {points.length === 1 ? "interval" : "intervals"}
        </small>
        <small>Newest</small>
      </div>
    </section>
  );
}
