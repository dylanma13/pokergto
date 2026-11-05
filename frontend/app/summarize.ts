import { reviewQueue } from "./review-schedule";
import { dataset, Row } from "./library";
import { depths, drill, Insights, Segment } from "./model";

const midnight = (time: number) => {
  const d = new Date(time);
  return Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()) / 86400000;
};
function segment(rows: Row[]): Segment {
  return {
    start: rows[0]?.time || 0,
    end: rows[rows.length - 1]?.time || 0,
    count: rows.length,
    hits: rows.filter((r) => r.accepted).length,
    loss: rows.reduce((n, r) => n + r.loss, 0),
    hands: new Set(rows.map((r) => r.handId)).size,
  };
}
function summarizeGroup(area: string, name: string, rows: Row[]) {
  const misses = rows.filter(
    (r) => !r.replay && !r.accepted && !r.context.uncertain,
  );
  const worst = misses.sort((a, b) => b.loss - a.loss)[0];
  const { count, hits, loss } = segment(rows);
  // Dampen small samples and individual large pots.
  const score =
    misses.reduce((s, r) => s + 0.35 + Math.log1p(Math.min(20, r.loss)), 0) /
    (count + 8);
  const slice = { name, count, hits, loss, average: loss / count };
  const c = worst?.context;
  const leak = worst && {
    area,
    name,
    count,
    loss,
    misses: misses.length,
    focus: c.focus,
    decision: worst.id,
    tentative: count < 8 || misses.length < 3,
    drill: {
      ...drill,
      players: c.players,
      position: worst.pos,
      depth: worst.imported
        ? depths.reduce((a, b) =>
            Math.abs(b - worst.depth) < Math.abs(a - worst.depth) ? b : a,
          )
        : worst.depth,
      opponentDepth: c.opponentDepth,
      profile: c.style,
      street: worst.street,
      spot: c.spot,
      tolerance: c.tolerance,
      exploit: c.exploit,
    },
  };
  return { slice, score, leak };
}
function metrics(rows: Row[]) {
  const hands = rows.filter((r) => r.context.mode === "Hand" && !r.replay);
  const pre = hands.filter((r) => r.street === "Preflop"),
    post = hands.filter((r) => r.street !== "Preflop");
  const raises = (r: Row) => r.action === "Raise" || r.action === "Bet";
  const unique = (list: Row[]) => new Set(list.map((r) => r.handId));
  const count = (
    name: string,
    list: Row[],
    made: (r: Row) => boolean,
    byHand = true,
  ) => {
    const size = (a: Row[]) => (byHand ? unique(a).size : a.length);
    return { name, made: size(list.filter(made)), attempts: size(list) };
  };
  const raisers = unique(pre.filter(raises));
  const flops = unique(post.filter((r) => r.street === "Flop"));
  return [
    count("VPIP", pre, (r) => raises(r) || r.action === "Call"),
    count("PFR", pre, raises),
    count(
      "3-bet",
      pre.filter((r) => r.context.raises === 1),
      raises,
    ),
    count(
      "Fold to 3-bet",
      pre.filter(
        (r) =>
          r.context.raises === 2 &&
          !r.context.preflopInitiator &&
          raisers.has(r.handId),
      ),
      (r) => r.action === "Fold",
    ),
    count(
      "Flop c-bet",
      post.filter((r) => r.context.flopCbetOpportunity),
      raises,
    ),
    count(
      "Showdown after flop",
      post.filter((r) => flops.has(r.handId)),
      (r) => r.context.showdown,
    ),
    count("Aggression", post, raises, false),
    count("Bet or raise", hands, raises, false),
  ];
}
export async function insights(period: number): Promise<Insights> {
  const { rows: all, learning } = await dataset(),
    now = midnight(Date.now());
  const rows = all.filter((r) => !period || midnight(r.time) > now - period);
  const days = new Set(rows.map((r) => midnight(r.time)));
  let streak = 0;
  for (let i = days.has(now) ? now : now - 1; days.has(i); i--) streak++;
  const groups: Insights["groups"] = {},
    candidates: ReturnType<typeof summarizeGroup>[] = [];
  const sessions: Row[][] = [],
    trend: Row[][] = [],
    width = Math.ceil(rows.length / 20);
  const buckets = new Map<string, Map<string, Row[]>>();
  rows.forEach((r, i) => {
    if (!i || r.time - rows[i - 1].time > 1800000) sessions.push([]);
    sessions[sessions.length - 1].push(r);
    if (i % width === 0) trend.push([]);
    trend[trend.length - 1].push(r);
    const c = r.context;
    const labels = {
      Street: r.street,
      Position: r.pos,
      Stack: r.depth + " BB",
      Opponent: c.style,
      Action: c.spot,
      Field: c.live + " players",
      Training: c.exploit ? "Exploit" : "Baseline",
      Mistake: r.accepted ? "" : c.focus,
    };
    for (const [area, name] of Object.entries(labels)) {
      if (!name) continue;
      if (!buckets.has(area)) buckets.set(area, new Map());
      const map = buckets.get(area)!;
      if (!map.has(name)) map.set(name, []);
      map.get(name)!.push(r);
    }
  });
  for (const [area, bucket] of buckets) {
    const ranked = Array.from(bucket, ([name, list]) =>
      summarizeGroup(area, name, list),
    ).sort((a, b) => b.score - a.score);
    groups[area] = ranked.map((r) => r.slice);
    if (area !== "Mistake" && area !== "Training") candidates.push(...ranked);
  }
  const leaks: Insights["leaks"] = [];
  for (const { leak } of candidates.sort((a, b) => b.score - a.score)) {
    if (leak && !leaks.some((l) => l.decision === leak.decision))
      leaks.push(leak);
    if (leaks.length === 3) break;
  }
  return {
    ...segment(rows),
    queue: reviewQueue(rows),
    days: days.size,
    streak,
    groups,
    leaks,
    learning,
    metrics: metrics(rows),
    sessions: sessions.reverse().slice(0, 30).map(segment),
    trend: trend.map(segment),
    uncertain: rows.filter((r) => r.context.uncertain).length,
    today: rows.filter((r) => midnight(r.time) === now).length,
  };
}
