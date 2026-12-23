// Instagram research mode: look someone up without falling into the feed.
// Search, profiles and single videos stay open while Instagram is locked; the home feed, Reels,
// Explore and everything else follow the rules as usual.
// Pure functions with no chrome.* calls, so they run in Node tests too.
import { DenialReason, hostFromUrl } from "./rules.js";

/** Videos or posts opened one after another before the next one has to be picked from a profile or search. */
export const VIDEOS_IN_A_ROW = 5;

export const Place = Object.freeze({
  Home: "home",
  Reels: "reels",
  Explore: "explore",
  Search: "search",
  Profile: "profile",
  Video: "video",
  Account: "account", // sign-in and account settings
  Other: "other",
});

const OPEN_PLACES = new Set([Place.Search, Place.Profile, Place.Video, Place.Account]);
const VIDEO_PATHS = new Set(["p", "reel", "tv"]);
const ACCOUNT_PATHS = new Set(["accounts", "challenge", "auth_platform", "two_factor", "oauth"]);
// First path segments that are Instagram's own pages, so they can't be someone's profile.
const NOT_PROFILES = new Set([
  "about", "ads", "api", "archive", "create", "developer", "direct", "directory", "emails", "graphql", "legal", "lite",
  "nametag", "notifications", "popular", "press", "privacy", "push", "session", "stories", "terms", "threads", "topics", "web",
  "your_activity",
]);
const HANDLE = /^[a-z0-9._]{1,30}$/i;

/** Which part of Instagram a URL is: { place, id? }. Null for any other site, help.instagram.com included. */
export function instagramPlace(url) {
  const host = hostFromUrl(url);
  if (!host || host.replace(/^(www|m)\./, "") !== "instagram.com") return null;
  const [first, second, third] = new URL(url).pathname.split("/").filter(Boolean);
  if (!first) return { place: Place.Home };
  const top = first.toLowerCase();
  if (VIDEO_PATHS.has(top)) return second ? { place: Place.Video, id: second } : { place: Place.Other };
  if (top === "reels") return { place: Place.Reels };
  if (top === "explore") {
    return ["search", "tags"].includes(second?.toLowerCase()) ? { place: Place.Search } : { place: Place.Explore };
  }
  if (ACCOUNT_PATHS.has(top)) return { place: Place.Account };
  // Highlights are pinned to one profile. Ordinary stories roll on into the next person's.
  if (top === "stories" && second?.toLowerCase() === "highlights") return { place: Place.Profile };
  if (NOT_PROFILES.has(top) || !HANDLE.test(first)) return { place: Place.Other };
  if (VIDEO_PATHS.has(second?.toLowerCase()) && third) return { place: Place.Video, id: third };
  return { place: Place.Profile };
}

// ---------- Videos in a row (one trail per tab) ----------

export function emptyTrail() {
  return { videos: [], from: null };
}

/**
 * Record a page view in a tab's trail. Opening a profile or search starts the count again.
 * Going back to a video already in the trail doesn't count twice. Returns the trail to keep.
 */
export function followTrail(trail, url) {
  const at = instagramPlace(url);
  if (at?.place === Place.Profile || at?.place === Place.Search) return { videos: [], from: url };
  if (at?.place !== Place.Video || trail.videos.includes(at.id) || trail.videos.length >= VIDEOS_IN_A_ROW) return trail;
  return { ...trail, videos: [...trail.videos, at.id] };
}

/** True for a video past the limit: one that followTrail wouldn't add. */
export function isPastLimit(trail, url) {
  const at = instagramPlace(url);
  return at?.place === Place.Video && trail.videos.length >= VIDEOS_IN_A_ROW && !trail.videos.includes(at.id);
}

// ---------- Access ----------

/** True when `url` is one of the pages research mode keeps open. */
export function isResearchPage(url, trail = emptyTrail()) {
  const at = instagramPlace(url);
  return Boolean(at) && OPEN_PLACES.has(at.place) && !isPastLimit(trail, url);
}

/**
 * Research mode only stands in for time that hasn't been earned yet. A Scheduled Block
 * (bedtime, say) or an unanswered daily commitment still locks everything.
 */
export function researchCanOpen(denials) {
  return denials.every((d) => d.reason === DenialReason.OutOfRewardTime || d.reason === DenialReason.CompleteToUnlockIncomplete);
}

// ---------- Looking something up from the locked page ----------

export function searchUrl(text) {
  const q = String(text || "").trim();
  return q ? `https://www.instagram.com/explore/search/keyword/?q=${encodeURIComponent(q)}` : null;
}

export function profileUrl(text) {
  const handle = String(text || "").trim().replace(/^@/, "");
  const url = `https://www.instagram.com/${handle}/`;
  return HANDLE.test(handle) && instagramPlace(url).place === Place.Profile ? url : null;
}
