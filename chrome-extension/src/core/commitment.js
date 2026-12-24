// Today's commitment ("What will you get done today?") shared across devices.
// One sync_records row per day: collection "commitment", record_id = day key (yyyyMMdd).
// The same payload is written by the phone, Chrome and (later) the iPad; see docs/CLOUD_SYNC.md.
// Pure: no chrome.* or network here.

export const COLLECTION = "commitment";
export const VERSION = 1;

const answered = (c) => c?.status === "done" || c?.status === "missed";

/** When this copy last changed: answering it, or else writing it. */
export function updatedAt(c) {
  return Number(c?.answeredAtMillis || c?.createdAtMillis || 0);
}

/** True when `a` should replace `b`. An answered commitment beats an unanswered one, then newest wins. */
export function wins(a, b) {
  if (!a) return false;
  if (!b) return true;
  if (answered(a) !== answered(b)) return answered(a);
  return updatedAt(a) > updatedAt(b);
}

export function toPayload(c) {
  const p = { v: VERSION, text: String(c.text), createdAtMs: Number(c.createdAtMillis) || 0, status: c.status || "pending" };
  if (c.minutes) p.minutes = Number(c.minutes);
  if (c.importance) p.importance = String(c.importance);
  if (c.reflection) p.reflection = String(c.reflection);
  if (c.answeredAtMillis) p.answeredAtMs = Number(c.answeredAtMillis);
  return p;
}

/** A server row → the local shape, or null when this client can't read it. */
export function fromRow(row) {
  const p = row?.payload;
  if (!row || row.deleted || !p || p.v !== VERSION || typeof p.text !== "string" || !p.text.trim()) return null;
  const c = { text: p.text.trim().slice(0, 280), createdAtMillis: Number(p.createdAtMs) || Number(row.updated_at_ms) || 0 };
  if (["pending", "done", "missed"].includes(p.status)) c.status = p.status;
  if (p.minutes) c.minutes = Number(p.minutes);
  if (p.importance) c.importance = String(p.importance);
  if (p.reflection) c.reflection = String(p.reflection);
  if (p.answeredAtMs) c.answeredAtMillis = Number(p.answeredAtMs);
  return c;
}

/**
 * Which days to send and which to take, for the given day keys only.
 * local: { [day]: commitment }, rows: server rows of the collection.
 */
export function planCommitments(local, rows, days) {
  const remote = {};
  for (const row of rows || []) {
    const c = fromRow(row);
    if (c && days.includes(row.record_id)) remote[row.record_id] = c;
  }
  const pushes = [];
  const applies = [];
  for (const day of days) {
    const mine = local?.[day] || null;
    const theirs = remote[day] || null;
    if (wins(mine, theirs)) pushes.push({ day, commitment: mine });
    else if (wins(theirs, mine)) applies.push({ day, commitment: theirs });
  }
  return { pushes, applies };
}
