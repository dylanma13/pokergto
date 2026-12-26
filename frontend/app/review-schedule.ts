import type { Row } from "./library";

const intervals = [1, 3, 7, 14, 30];
export type ReviewSchedule = { streak: number; due: number };

export function shouldReview(row: Row) {
  return !row.accepted && !row.context.uncertain && !row.replay;
}

// The source row owns its schedule, even if the user retries a retry.
// Calendar days keep a local review at the same time across DST changes.
export function nextReview(
  row: Row,
  accepted: boolean,
  now: number,
): ReviewSchedule {
  const streak = accepted
    ? Math.min(intervals.length, (row.review?.streak ?? 0) + 1)
    : 0;
  const due = new Date(now);
  if (streak) due.setDate(due.getDate() + intervals[streak - 1]);
  else due.setMinutes(due.getMinutes() + 10);
  return { streak, due: due.getTime() };
}

export function reviewQueue(rows: Row[], now = Date.now()) {
  const scheduled = rows
    .filter(shouldReview)
    .map((r) => ({ id: r.id, due: r.review?.due ?? r.time, loss: r.loss }));
  scheduled.sort((a, b) => a.due - b.due || b.loss - a.loss || a.id - b.id);
  const ready = scheduled.filter((s) => s.due <= now);
  return {
    ids: ready.slice(0, 5).map((s) => s.id),
    count: ready.length,
    next: scheduled[ready.length]?.due,
  };
}
