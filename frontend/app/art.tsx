export function Brand() {
  return (
    <div className="brand">
      <svg width="32" height="33" viewBox="0 0 32 33" aria-hidden="true">
        <path
          fill="currentColor"
          d="M16 1C11 8 1 12 1 20C1 28 10 30 15 24L11 32H22L18 24C24 30 31 27 31 20C31 12 21 8 16 1"
        />
        <path
          fill="#161619"
          d="M10 22L13 11H16L19 17L20.5 11H23.5L20.5 22H17.5L14.5 16L13 22Z"
        />
      </svg>
      NoLimit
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
const faceNames: Record<string, string> = {
  A: "Ace",
  K: "King",
  Q: "Queen",
  J: "Jack",
  T: "Ten",
};
export function Card({ code }: { code?: string }) {
  if (!code) return <div className="card back" />;
  return (
    <div
      className={"card " + code[1]}
      role="img"
      aria-label={(faceNames[code[0]] ?? code[0]) + " of " + suitNames[code[1]]}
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
      <ellipse rx="62" ry="27" cy="8" opacity=".5" fill="#120d0d" />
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
            stroke="#151213"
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
      <Chip x={115} y={117} n={3} color="#232329" />
    </svg>
  );
}
