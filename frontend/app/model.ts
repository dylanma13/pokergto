export type Settings = {
  mode: string;
  players: number;
  position: string;
  depth: number;
  opponentDepth: number;
  profile: string;
  street: string;
  spot: string;
  hole: string;
  board: string;
  tolerance: number;
  exploit: boolean;
  deep: boolean;
  natural?: boolean;
  allLive?: boolean;
  potBefore?: number;
  facingSize?: number;
  seats?: Record<string, SeatConfig>;
};
export const defaults: Settings = {
  mode: "Hand",
  players: 6,
  position: "Random",
  depth: 100,
  opponentDepth: 100,
  profile: "Mixed",
  street: "Random",
  spot: "Random",
  hole: "",
  board: "",
  tolerance: 10,
  exploit: false,
  deep: false,
};
export const depths = [10, 20, 30, 40, 50, 75, 100, 150, 200, 250, 300, 500];
export const profiles = [
  "Mixed",
  "GTO",
  "Nit",
  "TAG",
  "LAG",
  "Calling station",
  "Maniac",
  "Recreational",
];
export const positions = (n: number) => [
  "Random",
  "BTN",
  ...(n === 2 ? [] : ["SB"]),
  "BB",
  ...[
    [],
    [],
    [],
    [],
    ["CO"],
    ["HJ", "CO"],
    ["UTG", "HJ", "CO"],
    ["UTG", "LJ", "HJ", "CO"],
    ["UTG", "UTG+1", "LJ", "HJ", "CO"],
    ["UTG", "UTG+1", "UTG+2", "LJ", "HJ", "CO"],
  ][n],
];
export type Seat = {
  pos: string;
  profile: string;
  stack: number;
  street: number;
  label: string;
  folded: boolean;
  cards: string[];
};
export type Hand = {
  id: string;
  step: number;
  settings: Settings;
  seats: Seat[];
  hero: number;
  street: string;
  board: string[];
  pot: number;
  call: number;
  min: number;
  max: number;
  canRaise: boolean;
  raiseName: string;
  done: boolean;
  result: string;
  log: string[];
  strength: string;
  draw: string;
  drawDetail?: string;
  live: number;
  raises: number;
  contestable: number;
  effective: number;
};
export type Option = {
  action: string;
  total: number;
  frequency: number;
  ev: number;
  stderr: number;
  folds: number;
};
export type Report = {
  equity: number;
  samples: number;
  odds: number;
  options: Option[];
  best: Option;
  accepted: boolean;
  loss: number;
  chosen: string;
  explanation: string;
  sizing: string;
  analysis?: Analysis;
};
export type Entry = {
  imported?: boolean;
  id: number;
  time: number;
  street: string;
  pos: string;
  depth: number;
  cards: string;
  group: string;
  choice: string;
  accepted: boolean;
  loss: number;
  equity: number;
  handId: string;
  bookmarked: boolean;
  note: string;
  replay: boolean;
};
export type History = {
  summary: { total: number; hands: number; correct: number; loss: number };
  rows: Entry[];
};
export const empty: History = {
  summary: { total: 0, hands: 0, correct: 0, loss: 0 },
  rows: [],
};
export const pct = (v: number) => Number((v * 100).toFixed(1)) + "%";
export const bb = (v: number) => Number((v / 10).toFixed(1));
export const describe = (o: Option) =>
  o.action +
  (o.total ? (o.action === "Raise" ? " to " : " ") + bb(o.total) + " BB" : "");
export async function api<T>(path: string, body?: object): Promise<T> {
  const response = await fetch(
    "/api/" + path,
    body
      ? {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(body),
        }
      : { cache: "no-store" },
  );
  const result = await response.json().catch(() => null);
  if (!response.ok || result === null)
    throw new Error(
      result?.message ||
        "Couldn’t reach the trainer. Check that NoLimit is running and try again.",
    );
  return result;
}
export type Analysis = {
  engine: string;
  iterations: number;
  rollouts: number;
  states: number;
  streets: number;
  nashConv: number | null;
  drift: number | null;
  rangeEquity: number;
  ranges: { pos: string; style: string; combos: number; topDecile: number }[];
  chosenEv: number;
  chosenError: number;
  custom: boolean;
  board: string;
  focus: string;
  uncertain: boolean;
  gapError?: number;
  enumerated?: boolean;
  exactEquity?: boolean;
  checkpoints?: {
    iterations: number;
    fold: number;
    passive: number;
    raise: number;
    gap: number | null;
  }[];
};
export type Slice = {
  name: string;
  count: number;
  hits: number;
  loss: number;
  average: number;
};
export type Segment = {
  start: number;
  end: number;
  count: number;
  hits: number;
  loss: number;
  hands: number;
};
export type Leak = {
  area: string;
  name: string;
  count: number;
  misses: number;
  loss: number;
  focus: string;
  decision: number;
  drill: Settings;
  tentative: boolean;
};
export type Insights = {
  queue: { ids: number[]; count: number; next?: number };
  count: number;
  hits: number;
  loss: number;
  hands: number;
  days: number;
  streak: number;
  uncertain: number;
  today: number;
  groups: Record<string, Slice[]>;
  sessions: Segment[];
  trend: Segment[];
  leaks: Leak[];
  metrics: { name: string; made: number; attempts: number }[];
  learning: {
    moves: number;
    correct: number;
    logLoss: number;
    baseline: number;
    influence: number;
    counts: number[];
    reads?: {
      street: string;
      price: string;
      faced: number;
      folded: number;
      recentFold: number;
    }[];
  };
};
export type Chart = {
  gap?: number | null;
  live: number;
  iterations: number;
  rollouts: number;
  pot: number;
  call: number;
  cells: Record<
    string,
    {
      equity: number;
      fold: number;
      passive: number;
      raise: number;
      options: Option[];
    }
  >;
};
export type Practice = {
  start: (s: Settings, count?: number) => void;
  replay: (id: number) => void;
};
export type SeatConfig = { depth: number; profile: string };
export type SavedTable = { title: string; config: Settings };
export type Decision = { hand: Hand; report: Report; timeline: Entry[] };
export type Result = { hand: Hand; report?: Report; decisionId?: number };
export const drill: Settings = {
  ...defaults,
  mode: "Drill",
};
export const friendly: Record<string, string> = {
  BTN: "Button",
  SB: "Small blind",
  BB: "Big blind",
  UTG: "Under the gun",
  HJ: "Hijack",
  CO: "Cutoff",
  LJ: "Lojack",
  Random: "Random",
};

export const shortStacks = [2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 15, 20, 25, 30];
export const shoveSpot = "Shove or fold";

export function shortStack(depth = 10, position = "Random"): Settings {
  return {
    ...drill,
    players: 2,
    profile: "GTO",
    street: "Preflop",
    spot: shoveSpot,
    depth,
    opponentDepth: depth,
    position,
  };
}

export function regularTable(settings: Settings) {
  return settings.spot === shoveSpot ? drill : settings;
}
