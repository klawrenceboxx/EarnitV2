// Pause policy. Pausing now lives in Settings (not on the block page): the user picks a rule,
// a reason and a length, waits a short countdown, and can only pause a few times a day.
// Pure functions so they run in Node tests too.

export const PAUSE_WAIT_CHOICES = [10, 30, 60]; // seconds of friction before a pause starts
export const PAUSES_PER_DAY_CHOICES = [1, 3, null]; // null = no limit
export const PAUSE_LENGTHS = [
  { id: "5m", label: "5 min", minutes: 5 },
  { id: "15m", label: "15 min", minutes: 15 },
  { id: "30m", label: "30 min", minutes: 30 },
  { id: "tomorrow", label: "Until tomorrow", minutes: null },
];
export const PAUSE_REASONS = ["For work or school", "A real break", "Messaging someone", "Honestly, just bored"];

export function defaultSettings() {
  return { pauseWaitSeconds: 10, pausesPerDay: 3, instagramResearch: false, youtubeResearch: false, linkedinResearch: false };
}

export function normalizeSettings(s = {}) {
  const d = defaultSettings();
  return {
    pauseWaitSeconds: PAUSE_WAIT_CHOICES.includes(s.pauseWaitSeconds) ? s.pauseWaitSeconds : d.pauseWaitSeconds,
    pausesPerDay: PAUSES_PER_DAY_CHOICES.includes(s.pausesPerDay) ? s.pausesPerDay : d.pausesPerDay,
    // No-feed mode, one switch per site: see research.js. The names are what earlier versions saved.
    instagramResearch: s.instagramResearch === true,
    youtubeResearch: s.youtubeResearch === true,
    linkedinResearch: s.linkedinResearch === true,
  };
}

/** How many pauses are left today, or null when there is no limit. */
export function pausesLeft(settings, used) {
  const limit = normalizeSettings(settings).pausesPerDay;
  return limit == null ? null : Math.max(0, limit - (used || 0));
}

/** When a pause of `lengthId` started at `now` ends. "Until tomorrow" ends at the next local midnight. */
export function pauseEndsAt(lengthId, now = new Date()) {
  const length = PAUSE_LENGTHS.find((l) => l.id === lengthId);
  if (!length) return null;
  if (length.minutes != null) return now.getTime() + length.minutes * 60_000;
  const midnight = new Date(now);
  midnight.setHours(24, 0, 0, 0);
  return midnight.getTime();
}

/** Keep the pause log to recent days only. */
export function prunePauseLog(log) {
  const keys = Object.keys(log).sort();
  while (keys.length > 30) delete log[keys.shift()];
  return log;
}
