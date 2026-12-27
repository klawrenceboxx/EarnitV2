import { test } from "node:test";
import assert from "node:assert/strict";
import { applyActivity, currentEntry, makeRule, RuleType } from "../src/core/rules.js";
import { normalizeSettings } from "../src/core/pauses.js";
import {
  applyResearch, composeUrl, emptyTrail, followTrail, isOverFeed, isPastLimit, isResearchPage, ownProfileUrl, profileUrl, researchCanOpen, researchPlace, searchUrl, singleVideoUrl, VIDEOS_IN_A_ROW,
} from "../src/core/research.js";

const ig = (path) => `https://www.instagram.com${path}`;

test("search, profiles and single videos are open", () => {
  for (const path of [
    "/explore/search/", "/explore/search/keyword/?q=study%20tips", "/explore/tags/studytok/",
    "/duolingo/", "/duolingo", "/duolingo/reels/", "/duolingo/tagged/", "/kaleel/saved/ideas/123/", "/stories/highlights/123/",
    "/p/ABC/", "/reel/ABC/", "/tv/ABC/", "/duolingo/reel/ABC/", "/duolingo/p/ABC/?img_index=2", "/accounts/login/",
  ]) assert.equal(isResearchPage(ig(path)), true, path);
});

test("the feed, Reels, Explore and other endless parts are not", () => {
  for (const path of [
    "/", "/?variant=following", "/reels/", "/reels/ABC/", "/Reels/", "/reels/audio/123/", "/explore/", "/explore/people/", "/explore/locations/1/x/",
    "/stories/duolingo/123/", "/direct/inbox/", "/popular/cats/", "/reel/", "/p/", "/some%20thing/", "/notifications/", "/accounts/activity/",
  ]) assert.equal(isResearchPage(ig(path)), false, path);
});

test("only instagram.com itself counts", () => {
  assert.equal(researchPlace("https://help.instagram.com/duolingo/"), null);
  assert.equal(researchPlace("https://notinstagram.com/duolingo/"), null);
  assert.equal(researchPlace("https://www.tiktok.com/@duolingo"), null);
  assert.equal(researchPlace("https://instagram.com/duolingo/").place, "profile");
});

test("the next video past the limit has to be picked from a profile or search", () => {
  let trail = followTrail(emptyTrail(), ig("/duolingo/"));
  for (let i = 0; i < VIDEOS_IN_A_ROW; i++) {
    assert.equal(isResearchPage(ig(`/reel/v${i}/`), trail), true);
    trail = followTrail(trail, ig(`/reel/v${i}/`));
  }
  assert.equal(isPastLimit(trail, ig("/reel/next/")), true);
  trail = followTrail(trail, ig("/reel/next/"));
  assert.equal(isResearchPage(ig("/reel/next/"), trail), false, "stays locked when checked again");
  assert.equal(isResearchPage(ig("/duolingo/p/v0/"), trail), true, "a video already opened stays open");
  assert.equal(followTrail(trail, ig("/")), trail, "the locked feed doesn't reset the count");
  assert.equal(trail.from, ig("/duolingo/"));
  assert.equal(isResearchPage(ig("/reel/next/"), followTrail(trail, ig("/explore/search/keyword/?q=x"))), true);
});

test("stands in for unearned time only", () => {
  const d = (...reasons) => reasons.map((reason) => ({ reason }));
  assert.equal(researchCanOpen(d("OutOfRewardTime", "CompleteToUnlockIncomplete")), true);
  assert.equal(researchCanOpen(d("OutOfRewardTime", "ScheduledBlockActive")), false);
  assert.equal(researchCanOpen(d("DailyCommitmentMissing")), false);
});

test("feeds and the video past the limit lock even with earned time, and nothing is spent", () => {
  const rule = { id: "r" };
  const earned = { allowed: true, denials: [], primaryDenial: null, spendRule: rule };
  const home = applyResearch(earned, ig("/"), emptyTrail());
  assert.equal(home.allowed, false);
  assert.equal(home.spendRule, null);
  assert.deepEqual(home.researchLock, { site: "instagram", place: "home", pastLimit: false, from: null, earned: true, spendRule: rule });
  let trail = followTrail(emptyTrail(), ig("/duolingo/"));
  for (let i = 0; i < VIDEOS_IN_A_ROW; i++) trail = followTrail(trail, ig(`/p/v${i}/`));
  const sixth = applyResearch(earned, ig("/p/next/"), trail);
  assert.equal(sixth.allowed, false);
  assert.equal(sixth.researchLock.pastLimit, true);
  const fifth = applyResearch(earned, ig("/p/v4/"), trail);
  assert.deepEqual([fifth.allowed, fifth.spendRule, fifth.research], [true, null, true]);
});

test("a Scheduled Block's verdict is left alone", () => {
  const denial = { rule: { id: "s" }, reason: "ScheduledBlockActive" };
  const verdict = { allowed: false, denials: [denial], primaryDenial: denial, spendRule: null };
  assert.equal(applyResearch(verdict, ig("/duolingo/"), emptyTrail()), verdict);
  assert.equal(applyResearch(verdict, ig("/"), emptyTrail()), verdict);
});

test("free pages don't spend Reward Time", () => {
  const rule = makeRule({ type: RuleType.EarnRewardTime, blockedDomains: ["instagram.com"], earnDomains: ["duolingo.com"] });
  const ledger = {};
  currentEntry(ledger, rule).productiveCreditedSeconds = 600;
  const use = (spend) => applyActivity({ rules: [rule], ledger, host: "www.instagram.com", seconds: 5, spend });
  use(false);
  assert.equal(currentEntry(ledger, rule).rewardConsumedSeconds, 0);
  use(true);
  assert.equal(currentEntry(ledger, rule).rewardConsumedSeconds, 5);
});

test("off by default", () => {
  assert.equal(normalizeSettings({ pauseWaitSeconds: 30 }).instagramResearch, false);
  assert.equal(normalizeSettings({ instagramResearch: true }).youtubeResearch, false);
  assert.equal(normalizeSettings({ youtubeResearch: true }).youtubeResearch, true);
  assert.equal(normalizeSettings({ instagramResearch: true }).instagramResearch, true);
  assert.equal(normalizeSettings({ instagramResearch: true, youtubeResearch: true }).linkedinResearch, false, "0.4.8's settings carry over; LinkedIn starts off");
});

test("looking something up", () => {
  assert.equal(searchUrl("instagram", " study tips "), ig("/explore/search/keyword/?q=study%20tips"));
  assert.equal(searchUrl("instagram", "  "), null);
  assert.equal(profileUrl("instagram", "@duolingo"), ig("/duolingo/"));
  for (const bad of ["study tips", "", "explore", "reels", "direct", "../reels"]) assert.equal(profileUrl("instagram", bad), null, bad);
});

const yt = (path) => `https://www.youtube.com${path}`;

test("YouTube: search, channels, playlists and single videos are open", () => {
  for (const path of [
    "/results?search_query=hooks", "/hashtag/studytok", "/@duolingo", "/@duolingo/videos", "/@duolingo/shorts", "/channel/UC123/videos", "/c/duolingo",
    "/user/duolingo", "/watch?v=abc", "/watch?v=abc&list=PL1&index=2", "/live/abc", "/playlist?list=PL1", "/feed/history", "/feed/playlists",
    "/upload", "/post/Ugkx123", "/@duolingo/posts?show_create_dialog=1",
  ]) assert.equal(isResearchPage(yt(path)), true, path);
  assert.equal(isResearchPage("https://m.youtube.com/watch?v=abc"), true);
});

test("YouTube: the home feed, Shorts and other feeds are not", () => {
  for (const path of ["/", "/?bp=1", "/shorts", "/shorts/", "/shorts/abc", "/feed/subscriptions", "/feed/trending", "/feed/explore", "/watch", "/gaming", "/channel", "/post"]) {
    assert.equal(isResearchPage(yt(path)), false, path);
  }
  assert.equal(researchPlace("https://music.youtube.com/"), null);
  assert.equal(isResearchPage("https://studio.youtube.com/channel/UC1/videos/upload?d=ud"), true, "uploading, and comments on your videos");
});

test("YouTube videos count toward the limit by their id", () => {
  let trail = followTrail(emptyTrail(), yt("/@duolingo"));
  for (let i = 0; i < VIDEOS_IN_A_ROW; i++) trail = followTrail(trail, yt(`/watch?v=v${i}`));
  assert.equal(isPastLimit(trail, yt("/watch?v=next")), true);
  assert.equal(isPastLimit(trail, yt("/watch?v=v0&t=30s")), false);
  assert.equal(isPastLimit(followTrail(trail, yt("/results?search_query=x")), yt("/watch?v=next")), false);
});

test("YouTube lookups, and one Short or reel on its own", () => {
  assert.equal(searchUrl("youtube", "study tips"), yt("/results?search_query=study%20tips"));
  assert.equal(profileUrl("youtube", "@some-one"), yt("/@some-one"));
  assert.equal(profileUrl("youtube", "study tips"), null);
  assert.equal(singleVideoUrl(yt("/shorts/abc?feature=share")), yt("/watch?v=abc"));
  assert.equal(singleVideoUrl(yt("/shorts")), null);
  for (const path of ["/reel/abc/", "/duolingo/reel/abc/?igsh=1", "/reels/abc/"]) assert.equal(singleVideoUrl(ig(path)), ig("/p/abc/"), path);
  for (const path of ["/reels/", "/reels/audio/123/", "/p/abc/", "/duolingo/"]) assert.equal(singleVideoUrl(ig(path)), null, path);
  assert.equal(singleVideoUrl(yt("/watch?v=abc")), null);
});

const li = (path) => `https://www.linkedin.com${path}`;

test("LinkedIn: search, profiles, single posts and writing a post are open", () => {
  for (const path of [
    "/search/results/all/?keywords=hooks", "/search/results/people/?keywords=sam", "/in/some-one-123/", "/in/me/recent-activity/all/",
    "/in/some-one/overlay/contact-info/", "/company/duolingo/", "/company/duolingo/posts/", "/company/123/admin/page-posts/published/", "/school/mit/",
    "/feed/update/urn:li:activity:7123/", "/feed/update/urn:li:activity:7123?commentUrn=x", "/feed/update/urn%3Ali%3Ashare%3A7123/",
    "/posts/some-one_hooks-activity-7123-AbCd", "/pulse/an-article-some-one/", "/comm/feed/update/urn:li:activity:7123/", "/comm/in/some-one/",
    "/feed/?shareActive=true", "/feed/?shareActive=true&text=hi", "/sharing/share-offsite/?url=x", "/shareArticle?mini=true&url=x", "/post/new/",
    "/article/new/", "/article/edit/7123/", "/mypreferences/d/categories/account",
  ]) assert.equal(isResearchPage(li(path)), true, path);
  assert.equal(isResearchPage("https://ca.linkedin.com/in/some-one"), true, "country addresses from search engines");
});

test("LinkedIn: the feed, notifications and everything else are not", () => {
  for (const path of [
    "/", "/feed", "/feed/", "/feed/?shareActive=false", "/comm/feed/", "/feed/following/", "/feed/hashtag/ai/", "/feed/update/", "/notifications/", "/comm/notifications/",
    "/company/123/admin/notifications/all/", "/company/123/admin/feed/following/", "/messaging/", "/mynetwork/", "/jobs/", "/games/", "/in/", "/posts/", "/article/", "/video/",
  ]) assert.equal(isResearchPage(li(path)), false, path);
  assert.equal(researchPlace(li("/notifications/")).place, "notifications");
  assert.equal(researchPlace("https://notlinkedin.com/in/some-one/"), null);
  assert.equal(researchPlace("https://business.linkedin.com/in/some-one/"), null);
});

test("LinkedIn posts count toward the limit, whichever address they have", () => {
  let trail = followTrail(emptyTrail(), li("/search/results/content/?keywords=x"));
  for (let i = 0; i < VIDEOS_IN_A_ROW; i++) trail = followTrail(trail, li(`/feed/update/urn:li:activity:${i}/`));
  assert.equal(isPastLimit(trail, li("/feed/update/urn:li:activity:99/")), true);
  assert.equal(isPastLimit(trail, li("/posts/some-one_hooks-activity-0-AbCd")), false, "the first one again");
  assert.equal(isResearchPage(li("/feed/?shareActive=true"), trail), true, "you can still write");
  assert.equal(isPastLimit(followTrail(trail, li("/in/me/recent-activity/all/")), li("/feed/update/urn:li:activity:99/")), false);
});

test("the feed's address stays open, but hidden, only while a post is being written on it", () => {
  const home = li("/feed/");
  const writing = followTrail(emptyTrail(), li("/feed/?shareActive=true"));
  assert.equal(isOverFeed(li("/feed/?shareActive=true"), emptyTrail()), true);
  assert.equal(followTrail(writing, home), writing, "LinkedIn drops the composer's address");
  assert.equal(isResearchPage(home, writing), true);
  assert.equal(isOverFeed(home, writing), true);
  assert.equal(isResearchPage(home, followTrail(writing, home, true)), false, "loading the feed as a new page locks it");
  for (const elsewhere of [li("/in/me/"), li("/feed/update/urn:li:activity:1/"), li("/notifications/"), "https://example.com/"]) {
    assert.equal(isResearchPage(home, followTrail(writing, elsewhere)), false, `after ${elsewhere}`);
  }
  assert.equal(isResearchPage(ig("/"), writing), false, "another site's feed");
  assert.equal(isOverFeed(li("/in/me/"), writing), false, "open pages show as usual");
  assert.equal(isOverFeed(li("/article/new/"), emptyTrail()), false, "no feed behind the article editor");
});

test("writing a post is locked by a Scheduled Block like the rest", () => {
  const denial = { rule: { id: "s" }, reason: "ScheduledBlockActive" };
  const verdict = { allowed: false, denials: [denial], primaryDenial: denial, spendRule: null };
  assert.equal(applyResearch(verdict, li("/feed/?shareActive=true"), emptyTrail()), verdict);
});

test("LinkedIn lookups go by name", () => {
  assert.equal(searchUrl("linkedin", "sam lee"), li("/search/results/all/?keywords=sam%20lee"));
  assert.equal(profileUrl("linkedin", "sam-lee"), null);
  assert.equal(isResearchPage(ownProfileUrl("linkedin")), true);
  for (const site of ["instagram", "youtube", "linkedin"]) assert.equal(isResearchPage(composeUrl(site)), true, site);
});
