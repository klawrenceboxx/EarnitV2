// No-feed mode (called research mode in the code and in saved settings): do what you came for on Instagram, YouTube or
// LinkedIn without falling into the feed. While it's on for a site that a rule covers, search, profiles (channels), single
// posts and videos, and writing a post are open and free. The home feed, Reels, Shorts, Explore, notifications and
// everything else are locked, even with earned time.
// Pure functions with no chrome.* calls, so they run in Node tests too.
import { DenialReason, hostFromUrl } from "./rules.js";

/** Videos or posts opened one after another before the next one has to be picked from a profile or search. */
export const VIDEOS_IN_A_ROW = 5;

export const NO_FEED_NAME = "No-feed mode";
export const NO_FEED_LINE = "Search, post and view profiles for free. The feed stays locked.";

/** Sites with a No-feed mode, and the setting that switches each one on. `who` and `items` are what the site calls things. */
export const RESEARCH_SITES = Object.freeze({
  instagram: { name: "Instagram", domain: "instagram.com", setting: "instagramResearch", who: "profile", items: "videos" },
  youtube: { name: "YouTube", domain: "youtube.com", setting: "youtubeResearch", who: "channel", items: "videos" },
  linkedin: { name: "LinkedIn", domain: "linkedin.com", setting: "linkedinResearch", who: "profile", items: "posts" },
});

export const Place = Object.freeze({
  Home: "home",
  Reels: "reels",
  Shorts: "shorts",
  Explore: "explore",
  Notifications: "notifications",
  Search: "search",
  Profile: "profile", // a profile, a channel, or a finite list such as one playlist
  Video: "video", // one video or one post
  Compose: "compose", // writing a post
  Account: "account", // sign-in and account settings
  Other: "other",
});

const OPEN_PLACES = new Set([Place.Search, Place.Profile, Place.Video, Place.Compose, Place.Account]);

/**
 * Which part of a research site a URL is: { site, place, id?, overFeed? }. Null for any other site.
 * `overFeed` marks a composer that opens on top of the feed, which then has to be hidden.
 */
export function researchPlace(url) {
  const host = hostFromUrl(url)?.replace(/^(www|m)\./, "");
  if (host === "instagram.com") return { site: "instagram", ...instagramPlace(new URL(url)) };
  if (host === "youtube.com") return { site: "youtube", ...youtubePlace(new URL(url)) };
  if (host === "studio.youtube.com") return { site: "youtube", place: Place.Compose }; // uploads and comments on them; no feed
  if (/^([a-z]{2}\.)?linkedin\.com$/.test(host)) return { site: "linkedin", ...linkedinPlace(new URL(url)) }; // ca.linkedin.com/in/…
  return null;
}

// ---------- Instagram ----------

const VIDEO_PATHS = new Set(["p", "reel", "tv"]);
const ACCOUNT_PATHS = new Set(["accounts", "challenge", "auth_platform", "two_factor", "oauth", "consent"]);
// First path segments that are Instagram's own pages, so they can't be someone's profile.
const NOT_PROFILES = new Set([
  "about", "ads", "api", "archive", "developer", "direct", "directory", "emails", "graphql", "legal", "lite",
  "nametag", "popular", "press", "privacy", "push", "session", "stories", "terms", "threads", "topics", "web",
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
  // Creating usually happens in a window over the current page, at that page's own address.
  if (top === "create") return { place: Place.Compose, overFeed: true };
  if (top === "notifications" || (top === "accounts" && second?.toLowerCase() === "activity")) return { place: Place.Notifications };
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
  if (top === "post") return second ? { place: Place.Video, id: `post:${second}` } : { place: Place.Other };
  if (top === "upload") return { place: Place.Compose };
  if (top === "live") return second ? { place: Place.Video, id: second } : { place: Place.Other };
  if (top === "shorts") return { place: Place.Shorts, id: second };
  if (top === "results" || top === "hashtag") return { place: Place.Search };
  if (first.startsWith("@") || (CHANNEL_PATHS.has(top) && second)) return { place: Place.Profile };
  if (top === "playlist") return { place: Place.Profile };
  if (top === "feed") return { place: YOUTUBE_LISTS.has(second?.toLowerCase()) ? Place.Profile : Place.Other };
  if (top === "signin" || top === "account") return { place: Place.Account };
  return { place: Place.Other };
}

// ---------- LinkedIn ----------

const PAGE_PATHS = new Set(["company", "school", "showcase"]);

/** The same post has several addresses; its number is in all of them. */
function linkedinPostId(segment) {
  return segment.match(/(?:activity|share|ugcpost)(?:-|:|%3a)(\d+)/)?.[1] || segment;
}

function linkedinPlace(url) {
  const path = url.pathname.toLowerCase().split("/").filter(Boolean);
  if (path[0] === "comm") path.shift(); // links in LinkedIn's emails
  const [first, second, third, fourth] = path;
  if (!first) return { place: Place.Home };
  if (first === "feed") {
    if (second === "update" && third) return { place: Place.Video, id: linkedinPostId(third) };
    if (second) return { place: Place.Other };
    return url.searchParams.get("shareActive") === "true" ? { place: Place.Compose, overFeed: true } : { place: Place.Home };
  }
  // Share links lead on to the address above. All of these count as over the feed, so it stays hidden whatever they show.
  if (first === "sharing" || first === "sharearticle" || (first === "post" && second === "new")) return { place: Place.Compose, overFeed: true };
  if (first === "article") return { place: second === "new" || second === "edit" ? Place.Compose : Place.Other };
  if ((first === "posts" || first === "pulse") && second) return { place: Place.Video, id: linkedinPostId(second) };
  if (first === "in" && second) return { place: Place.Profile };
  if (PAGE_PATHS.has(first) && second) {
    // A page's admin area has a feed and notifications of its own.
    if (third === "admin" && fourth === "notifications") return { place: Place.Notifications };
    return { place: third === "admin" && fourth === "feed" ? Place.Other : Place.Profile };
  }
  if (first === "search") return { place: Place.Search };
  if (first === "notifications") return { place: Place.Notifications };
  if (["mypreferences", "psettings", "login", "uas", "checkpoint", "oauth", "authwall"].includes(first)) return { place: Place.Account };
  return { place: Place.Other };
}

// ---------- Videos in a row (one trail per tab) ----------

const videoKey = (at) => `${at.site}:${at.id}`;

export function emptyTrail() {
  return { videos: [], from: null };
}

/** The trail once the tab is done writing a post over the feed. */
export function stopComposing(trail) {
  if (!trail.composing) return trail;
  const { composing, ...rest } = trail;
  return rest;
}

/**
 * Record a page view in a tab's trail. Opening a profile or search starts the count again.
 * Going back to a video already in the trail doesn't count twice. Returns the trail to keep.
 * `composing` is the site a post is being written on over the feed. The site may drop the composer's address while it is
 * open, so it lasts until the tab goes somewhere else or, with `fresh`, loads the feed as a new page.
 */
export function followTrail(trail, url, fresh = false) {
  const at = researchPlace(url);
  if (at?.overFeed) return trail.composing === at.site ? trail : { ...trail, composing: at.site };
  if (at?.place === Place.Profile || at?.place === Place.Search) return { videos: [], from: url };
  if (fresh || !isComposing(trail, at)) trail = stopComposing(trail);
  if (at?.place !== Place.Video || trail.videos.includes(videoKey(at)) || trail.videos.length >= VIDEOS_IN_A_ROW) return trail;
  return { ...trail, videos: [...trail.videos, videoKey(at)] };
}

const isComposing = (trail, at) => at?.place === Place.Home && trail.composing === at.site;

/** True when a post is being written on top of the feed here, so the feed behind it has to be hidden. */
export function isOverFeed(url, trail) {
  const at = researchPlace(url);
  return Boolean(at?.overFeed) || isComposing(trail, at);
}

/** True for a video past the limit: one that followTrail wouldn't add. */
export function isPastLimit(trail, url) {
  const at = researchPlace(url);
  return at?.place === Place.Video && trail.videos.length >= VIDEOS_IN_A_ROW && !trail.videos.includes(videoKey(at));
}

// ---------- Access ----------

/** True when `url` is one of the pages No-feed mode keeps open. */
export function isResearchPage(url, trail = emptyTrail()) {
  const at = researchPlace(url);
  return Boolean(at) && (OPEN_PLACES.has(at.place) || isComposing(trail, at)) && !isPastLimit(trail, url);
}

/**
 * No-feed mode only stands in for time that hasn't been earned yet. A Scheduled Block
 * (bedtime, say) or an unanswered daily commitment still locks everything.
 */
export function researchCanOpen(denials) {
  return denials.every((d) => d.reason === DenialReason.OutOfRewardTime || d.reason === DenialReason.CompleteToUnlockIncomplete);
}

/**
 * What No-feed mode makes of the rules' verdict (from evaluateHost) on a page of a site it covers.
 * It decides on its own whether the page is open, so earned time is neither needed nor spent.
 * `research` marks an open page, `overFeed` one where the feed must be hidden; `researchLock` a locked one, with what the
 * rules alone would have allowed.
 */
export function applyResearch(verdict, url, trail) {
  if (!researchCanOpen(verdict.denials)) return verdict;
  if (isResearchPage(url, trail)) return { ...verdict, allowed: true, primaryDenial: null, spendRule: null, research: true, overFeed: isOverFeed(url, trail) };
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
  return {
    instagram: `https://www.instagram.com/explore/search/keyword/?q=${q}`,
    youtube: `https://www.youtube.com/results?search_query=${q}`,
    linkedin: `https://www.linkedin.com/search/results/all/?keywords=${q}`,
  }[site];
}

/** Where to write a post. Instagram has no address for it, so this is a page of yours with Create in its menu. */
export function composeUrl(site) {
  return {
    instagram: "https://www.instagram.com/accounts/edit/",
    youtube: "https://www.youtube.com/upload",
    linkedin: "https://www.linkedin.com/feed/?shareActive=true",
  }[site];
}

/** Your own profile, on the one site where its address is the same for everyone. */
export function ownProfileUrl(site) {
  return site === "linkedin" ? "https://www.linkedin.com/in/me/" : null;
}

/** Null for LinkedIn, where people are found by name rather than by handle. */
export function profileUrl(site, text) {
  if (site === "linkedin") return null;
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
