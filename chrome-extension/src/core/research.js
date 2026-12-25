// Research mode: look something up on Instagram or YouTube without falling into the feed.
// While it's on for a site that a rule covers, search, profiles (channels) and single videos are open
// and free. The home feed, Reels, Shorts, Explore and everything else are locked, even with earned time.
// Pure functions with no chrome.* calls, so they run in Node tests too.
import { DenialReason, hostFromUrl } from "./rules.js";

/** Videos or posts opened one after another before the next one has to be picked from a profile or search. */
export const VIDEOS_IN_A_ROW = 5;

/** Sites with a research mode, and the setting that switches each one on. */
export const RESEARCH_SITES = Object.freeze({
  instagram: { name: "Instagram", domain: "instagram.com", setting: "instagramResearch" },
  youtube: { name: "YouTube", domain: "youtube.com", setting: "youtubeResearch" },
});

export const Place = Object.freeze({
  Home: "home",
  Reels: "reels",
  Shorts: "shorts",
  Explore: "explore",
  Search: "search",
  Profile: "profile", // a profile, a channel, or a finite list such as one playlist
  Video: "video",
  Account: "account", // sign-in and account settings
  Other: "other",
});

const OPEN_PLACES = new Set([Place.Search, Place.Profile, Place.Video, Place.Account]);

/** Which part of a research site a URL is: { site, place, id? }. Null for any other site. */
export function researchPlace(url) {
  const host = hostFromUrl(url)?.replace(/^(www|m)\./, "");
  if (host === "instagram.com") return { site: "instagram", ...instagramPlace(new URL(url)) };
  if (host === "youtube.com") return { site: "youtube", ...youtubePlace(new URL(url)) };
  return null;
}

// ---------- Instagram ----------

const VIDEO_PATHS = new Set(["p", "reel", "tv"]);
const ACCOUNT_PATHS = new Set(["accounts", "challenge", "auth_platform", "two_factor", "oauth"]);
// First path segments that are Instagram's own pages, so they can't be someone's profile.
const NOT_PROFILES = new Set([
  "about", "ads", "api", "archive", "create", "developer", "direct", "directory", "emails", "graphql", "legal", "lite",
  "nametag", "notifications", "popular", "press", "privacy", "push", "session", "stories", "terms", "threads", "topics", "web",
  "your_activity",
]);
const HANDLE = /^[a-z0-9._-]{1,30}$/i;

function instagramPlace(url) {
  const [first, second, third] = url.pathname.split("/").filter(Boolean);
  if (!first) return { place: Place.Home };
  const top = first.toLowerCase();
  if (VIDEO_PATHS.has(top)) return second ? { place: Place.Video, id: second } : { place: Place.Other };
  if (top === "reels") return { place: Place.Reels, id: second === "audio" ? undefined : second };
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

// ---------- YouTube ----------

const CHANNEL_PATHS = new Set(["channel", "c", "user"]);
// Lists that end: your own library, not the feeds YouTube keeps filling.
const YOUTUBE_LISTS = new Set(["playlists", "library", "you", "history", "channels"]);

function youtubePlace(url) {
  const [first, second] = url.pathname.split("/").filter(Boolean);
  if (!first) return { place: Place.Home };
  const top = first.toLowerCase();
  if (top === "watch") {
    const id = url.searchParams.get("v");
    return id ? { place: Place.Video, id } : { place: Place.Other };
  }
  if (top === "live") return second ? { place: Place.Video, id: second } : { place: Place.Other };
  if (top === "shorts") return { place: Place.Shorts, id: second };
  if (top === "results" || top === "hashtag") return { place: Place.Search };
  if (first.startsWith("@") || (CHANNEL_PATHS.has(top) && second)) return { place: Place.Profile };
  if (top === "playlist") return { place: Place.Profile };
  if (top === "feed") return { place: YOUTUBE_LISTS.has(second?.toLowerCase()) ? Place.Profile : Place.Other };
  if (top === "signin" || top === "account") return { place: Place.Account };
  return { place: Place.Other };
}

// ---------- Videos in a row (one trail per tab) ----------

const videoKey = (at) => `${at.site}:${at.id}`;

export function emptyTrail() {
  return { videos: [], from: null };
}

/**
 * Record a page view in a tab's trail. Opening a profile or search starts the count again.
 * Going back to a video already in the trail doesn't count twice. Returns the trail to keep.
 */
export function followTrail(trail, url) {
  const at = researchPlace(url);
  if (at?.place === Place.Profile || at?.place === Place.Search) return { videos: [], from: url };
  if (at?.place !== Place.Video || trail.videos.includes(videoKey(at)) || trail.videos.length >= VIDEOS_IN_A_ROW) return trail;
  return { ...trail, videos: [...trail.videos, videoKey(at)] };
}

/** True for a video past the limit: one that followTrail wouldn't add. */
export function isPastLimit(trail, url) {
  const at = researchPlace(url);
  return at?.place === Place.Video && trail.videos.length >= VIDEOS_IN_A_ROW && !trail.videos.includes(videoKey(at));
}

// ---------- Access ----------

/** True when `url` is one of the pages research mode keeps open. */
export function isResearchPage(url, trail = emptyTrail()) {
  const at = researchPlace(url);
  return Boolean(at) && OPEN_PLACES.has(at.place) && !isPastLimit(trail, url);
}

/**
 * Research mode only stands in for time that hasn't been earned yet. A Scheduled Block
 * (bedtime, say) or an unanswered daily commitment still locks everything.
 */
export function researchCanOpen(denials) {
  return denials.every((d) => d.reason === DenialReason.OutOfRewardTime || d.reason === DenialReason.CompleteToUnlockIncomplete);
}

/**
 * What research mode makes of the rules' verdict (from evaluateHost) on a page of a site it covers.
 * It decides on its own whether the page is open, so earned time is neither needed nor spent.
 * `research` marks an open page; `researchLock` a locked one, with what the rules alone would have allowed.
 */
export function applyResearch(verdict, url, trail) {
  if (!researchCanOpen(verdict.denials)) return verdict;
  if (isResearchPage(url, trail)) return { ...verdict, allowed: true, primaryDenial: null, spendRule: null, research: true };
  const at = researchPlace(url);
  return {
    ...verdict,
    allowed: false,
    spendRule: null,
    researchLock: { site: at.site, place: at.place, pastLimit: isPastLimit(trail, url), from: trail.from, earned: verdict.allowed, spendRule: verdict.spendRule },
  };
}

// ---------- Looking something up from the locked page ----------

export function searchUrl(site, text) {
  const q = encodeURIComponent(String(text || "").trim());
  if (!q) return null;
  return site === "youtube" ? `https://www.youtube.com/results?search_query=${q}` : `https://www.instagram.com/explore/search/keyword/?q=${q}`;
}

export function profileUrl(site, text) {
  const handle = String(text || "").trim().replace(/^@/, "");
  if (!HANDLE.test(handle)) return null;
  const url = site === "youtube" ? `https://www.youtube.com/@${handle}` : `https://www.instagram.com/${handle}/`;
  return researchPlace(url).place === Place.Profile ? url : null;
}

/**
 * One Short or reel on its own page, where the next one isn't a swipe away. Null for other pages.
 * Instagram sends a /reel/ link that is opened directly on to /reels/, its endless feed; /p/ stays put.
 */
export function singleVideoUrl(url) {
  const at = researchPlace(url);
  if (!at?.id) return null;
  const id = encodeURIComponent(at.id);
  if (at.place === Place.Shorts) return `https://www.youtube.com/watch?v=${id}`;
  if (at.place === Place.Reels || (at.site === "instagram" && /\/reel\//i.test(new URL(url).pathname))) return `https://www.instagram.com/p/${id}/`;
  return null;
}
