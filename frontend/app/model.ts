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
};
export const defaults: Settings = {
  mode: "Hand",
  players: 6,
  position: "BTN",
  depth: 100,
  opponentDepth: 100,
  profile: "Mixed",
  street: "Random",
  spot: "Random",
  hole: "",
  board: "",
  tolerance: 10,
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
};
export type Option = {
  action: string;
  total: number;
  frequency: number;
  ev: number;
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
};
export type Entry = {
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
  o.action + (o.total ? " " + bb(o.total) + " BB" : "");
let token = "";
export async function api<T>(path: string, body?: object): Promise<T> {
  const form = body instanceof URLSearchParams;
  const res = await fetch(
    "/api/" + path,
    body
      ? {
          method: "POST",
          headers: {
            "X-CSRF-TOKEN": token,
            "Content-Type": form
              ? "application/x-www-form-urlencoded"
              : "application/json",
          },
          body: form ? body : JSON.stringify(body),
        }
      : { cache: "no-store" },
  );
  const data = await res.json().catch(() => null);
  if (!res.ok)
    throw new Error(
      data?.message ||
        (res.status === 401 && path === "login"
          ? "Check your username and password."
          : [401, 403].includes(res.status)
            ? "Session expired. Refresh to sign in again."
            : "Request failed. Check your connection and try again."),
    );
  if (path === "session") token = data.csrf;
  return data;
}
