export function Brand() {
  return (
    <div className="brand">
      <svg viewBox="0 0 40 40" width="38" height="38" fill="currentColor">
        <path d="M20 1C14 9 2 14 2 23c0 8 9 13 16 7l-4 8h12l-4-8c7 6 16 1 16-7C38 14 26 9 20 1" />
        <path
          d="M8 22q5-7 12-2t13-1M10 27q4-6 10-2t10 0"
          stroke="#0b1716"
          strokeWidth="2.6"
          fill="none"
        />
      </svg>
      River<span>Lab</span>
    </div>
  );
}
const suits: Record<string, string> = { h: "♥", s: "♠", d: "♦", c: "♣" };
const suitNames: Record<string, string> = {
  h: "hearts",
  s: "spades",
  d: "diamonds",
  c: "clubs",
};
export function Card({ code }: { code?: string }) {
  if (!code) return <div className="card back" />;
  return (
    <div
      className={"card " + code[1]}
      aria-label={code[0] + " of " + suitNames[code[1]]}
    >
      <strong>{code[0]}</strong>
      <em>{suits[code[1]]}</em>
    </div>
  );
}
export function Chip({
  x,
  y,
  color,
  n = 1,
  scale = 1,
}: {
  x: number;
  y: number;
  color: string;
  n?: number;
  scale?: number;
}) {
  return (
    <g transform={"translate(" + x + " " + y + ") scale(" + scale + ")"}>
      <ellipse
        rx="62"
        ry="27"
        cy="8"
        opacity=".5"
        fill="#031512"
        filter="url(#blur)"
      />
      {Array.from({ length: n }, (_, i) => (
        <g key={i} transform={"translate(0 " + -i * 11 + ")"}>
          <path d="M-59 -11V0a59 25 0 0 0 118 0v-11" fill={color} />
          <path
            d="M-51 1v12l10 5V6M-9 13v12H9V13M42 6v12l10-5V1"
            fill="#fff4d6"
          />
          <path
            d="M-59 -11V0a59 25 0 0 0 118 0v-11"
            fill="url(#chipShade)"
            stroke="#061411"
            strokeWidth="1"
          />
          <g transform="translate(0 -11) scale(1 .435)">
            <circle r="59" fill={color} stroke="#ffffff77" strokeWidth="2" />
            <circle
              r="49"
              fill="none"
              stroke="#fff5d7"
              strokeWidth="19"
              strokeDasharray="15 23.485"
            />
            <circle r="39" fill="none" stroke="#071514" strokeWidth="2" />
            <circle
              r="34"
              fill="none"
              stroke="#fff5d7"
              strokeDasharray="4 4"
              strokeWidth="2"
            />
            <path
              d="M0 -24Q-35 4 -14 13Q-8 16 -3 10L-8 22H8L3 10Q8 16 14 13Q35 4 0 -24"
              fill="#fff5d7"
            />
          </g>
        </g>
      ))}
    </g>
  );
}
export function Artwork() {
  return (
    <svg className="art" viewBox="0 0 650 440" aria-hidden="true">
      <defs>
        <filter id="blur">
          <feGaussianBlur stdDeviation="10" />
        </filter>
        <linearGradient id="paper" x1="0" x2="1" y1="0" y2="1">
          <stop stopColor="#fffdf5" />
          <stop offset="1" stopColor="#d9d8c9" />
        </linearGradient>
        <linearGradient id="chipShade">
          <stop stopOpacity=".65" />
          <stop offset=".45" stopOpacity=".15" />
          <stop offset=".8" stopOpacity=".4" />
          <stop offset="1" stopOpacity=".75" />
        </linearGradient>
      </defs>
      {["♠", "♥"].map((s, i) => (
        <g
          key={s}
          transform={
            i
              ? "translate(292 51) rotate(12 90 136)"
              : "translate(138 64) rotate(-15 90 136)"
          }
        >
          <rect
            x="-5"
            y="14"
            width="210"
            height="293"
            rx="14"
            opacity=".55"
            filter="url(#blur)"
          />
          <rect y="5" width="206" height="298" rx="14" fill="#a6a997" />
          <rect
            width="206"
            height="298"
            rx="14"
            fill="url(#paper)"
            stroke="#fff"
          />
          <g fill={i ? "#d43542" : "#0b201e"}>
            {[0, 180].map((d) => (
              <g
                key={d}
                transform={"rotate(" + d + " 103 149)"}
                textAnchor="middle"
              >
                <text
                  x="28"
                  y="49"
                  fontSize="51"
                  fontWeight="700"
                  fontFamily="Georgia,serif"
                >
                  A
                </text>
                <text x="28" y="83" fontSize="40" fontFamily="serif">
                  {s}
                </text>
              </g>
            ))}
            {i ? (
              <path d="M103 209C91 191 40 165 50 130C59 98 89 103 103 122C117 103 147 98 156 130C166 165 115 191 103 209" />
            ) : (
              <path d="M103 86C87 112 42 130 49 165C55 190 83 195 97 174Q95 198 79 211H127Q111 198 109 174C123 195 151 190 157 165C164 130 119 112 103 86" />
            )}
          </g>
        </g>
      ))}
      <Chip x={115} y={350} n={7} color="#14262a" />
      <Chip x={203} y={381} n={4} color="#cb4747" />
      <Chip x={502} y={353} n={9} color="#e4ae52" />
      <Chip x={402} y={388} n={3} color="#137d61" />
      <Chip x={310} y={385} color="#14262a" />
      <Chip x={550} y={389} color="#cb4747" scale={0.85} />
    </svg>
  );
}
export function PotChips() {
  return (
    <svg width="60" height="37" viewBox="0 0 245 145" aria-hidden="true">
      <defs>
        <linearGradient id="chipShade">
          <stop stopOpacity=".55" />
          <stop offset=".5" stopOpacity=".05" />
          <stop offset="1" stopOpacity=".5" />
        </linearGradient>
      </defs>
      <Chip x={65} y={92} n={5} color="#d4a341" />
      <Chip x={162} y={89} n={6} color="#bc444d" />
      <Chip x={115} y={117} n={3} color="#193231" />
    </svg>
  );
}
