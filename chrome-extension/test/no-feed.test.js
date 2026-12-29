// No-feed mode in the real worker: feeds stay locked with earned time, writing a post hides the feed, and posting ends on "Posted".
import { test, mock } from "node:test";
import assert from "node:assert/strict";
import { fakeChrome, startWorker, earnRule, settle } from "./helpers/fakeChrome.js";
import { todayKey, makeRule, ruleSignature, emptyEntry } from "../src/core/rules.js";

const ON = { instagramResearch: true, youtubeResearch: true, linkedinResearch: true };
const FEED = "https://www.linkedin.com/feed/";
const WRITE = `${FEED}?shareActive=true`;

/** The worker with 10 minutes earned on one rule for all three sites, and one tab at `url`. */
async function worker({ settings = ON, url = "https://example.com/", ...local } = {}) {
  const rule = makeRule(earnRule({ blockedDomains: ["linkedin.com", "instagram.com", "youtube.com"] }));
  const entry = { ...emptyEntry(todayKey(), ruleSignature(rule)), bonusIssuedSeconds: 600 };
  const c = await startWorker(fakeChrome({ local: { rules: [rule], ledger: { e: entry }, settings, ...local }, tabs: [{ id: 1, url }] }));
  c.sent = [];
  c._pages[1] = { receive: (m) => c.sent.push(m.type) };
  c.load = async (to) => { c._tabs[0].url = to; c.webNavigation.onBeforeNavigate.fire({ tabId: 1, frameId: 0, url: to }); await settle(15); };
  c.move = async (to) => { c._tabs[0].url = to; c.webNavigation.onHistoryStateUpdated.fire({ tabId: 1, frameId: 0, url: to }); await settle(15); };
  c.tick = (to) => c.message({ type: "tick", url: to, elapsedMs: 5000 }, { tab: { id: 1 } });
  c.publish = async (over = {}) => {
    mock.timers.enable({ apis: ["setTimeout"] }); // skip the wait before moving on
    c.webRequest.onCompleted.fire({ tabId: 1, method: "POST", statusCode: 200, ...over });
    mock.timers.tick(2100);
    mock.timers.reset();
    await settle(15);
  };
  return c;
}
const at = (c) => c._tabs[0].url;
const lockedFor = (c) => new URL(at(c)).searchParams.get("url");

test("feeds, Shorts, Reels, Explore and notifications lock with time earned, and nothing is spent", async () => {
  const c = await worker();
  for (const url of [
    FEED, "https://www.linkedin.com/notifications/", "https://www.instagram.com/", "https://www.instagram.com/reels/", "https://www.instagram.com/explore/",
    "https://www.instagram.com/notifications/", "https://www.youtube.com/", "https://www.youtube.com/shorts/abc",
  ]) {
    await c.load(url);
    assert.equal(lockedFor(c), url);
  }
  for (const url of ["https://www.linkedin.com/in/me/", "https://www.linkedin.com/search/results/all/?keywords=x", WRITE, "https://studio.youtube.com/"]) {
    await c.load(url);
    assert.equal(at(c), url);
    const res = await c.tick(url);
    assert.deepEqual([res.allowed, res.research, res.remainingSeconds], [true, true, null], url);
  }
  assert.equal(c._local.ledger.e.rewardConsumedSeconds, 0);
});

test("0.4.8's switches keep working and LinkedIn starts off", async () => {
  const c = await worker({ settings: { pauseWaitSeconds: 10, pausesPerDay: 3, instagramResearch: true, youtubeResearch: true } });
  await c.load("https://www.instagram.com/");
  assert.equal(lockedFor(c), "https://www.instagram.com/");
  await c.load(FEED);
  assert.equal(at(c), FEED, "earned time still opens LinkedIn");
  assert.equal((await c.tick(FEED)).remainingSeconds, 595);
});

test("the feed behind LinkedIn's composer is hidden, also after LinkedIn drops the composer's address", async () => {
  const c = await worker();
  await c.load(WRITE);
  assert.deepEqual(c.sent, ["overFeed"]);
  assert.equal((await c.tick(WRITE)).overFeed, true);
  await c.move(FEED);
  assert.equal(at(c), FEED);
  assert.equal((await c.tick(FEED)).overFeed, true);
  await c.move("https://www.linkedin.com/in/me/");
  assert.equal((await c.tick("https://www.linkedin.com/in/me/")).overFeed, false);
  await c.move(FEED);
  assert.equal(lockedFor(c), FEED, "back to the feed without writing");
});

test("reloading the feed after writing locks it", async () => {
  const c = await worker();
  await c.load(WRITE);
  await c.move(FEED);
  await c.load(FEED);
  assert.equal(lockedFor(c), FEED);
});

test("closing the composer without posting locks the feed", async () => {
  const c = await worker();
  await c.load(WRITE);
  await c.message({ type: "composerClosed" }, { tab: { id: 1 } });
  assert.equal(lockedFor(c), "https://www.linkedin.com/");
  await c.load(WRITE);
  await c.message({ type: "composerClosed", missing: true }, { tab: { id: 1 } });
  assert.equal(new URL(at(c)).searchParams.get("missing"), "composer");
  const info = await c.message({ type: "blockInfo", url: lockedFor(c) }, { tab: { id: 1 } });
  assert.deepEqual([info.allowed, info.lookup.place], [false, "home"], "and the lock screen agrees");
});

for (const [name, url] of [["over the feed", WRITE], ["from a profile", "https://www.linkedin.com/in/me/"], ["on Instagram", "https://www.instagram.com/duolingo/"]]) {
  test(`publishing ${name} ends on the Posted screen`, async () => {
    const c = await worker();
    await c.load(url);
    await c.publish();
    assert.match(at(c), name === "on Instagram" ? /blocked\.html\?posted=instagram$/ : /blocked\.html\?posted=linkedin$/);
    await c.load(FEED);
    assert.equal(lockedFor(c), FEED);
  });
}

test("Posted also replaces the lock screen when the site jumps to its feed after publishing", async () => {
  const c = await worker();
  await c.load("https://www.linkedin.com/in/me/");
  await c.move(FEED);
  assert.equal(lockedFor(c), FEED);
  await c.publish();
  assert.match(at(c), /posted=linkedin$/);
  await c.publish();
  assert.match(at(c), /posted=linkedin$/);
  await c.load("https://example.com/");
  await c.publish();
  assert.equal(at(c), "https://example.com/", "gone elsewhere: left alone");
});

test("the page's last report as it closes doesn't put the lock screen in place of the next one", async () => {
  for (const [leave, expected] of [[(c) => c.publish(), /posted=linkedin$/], [(c) => c.message({ type: "composerClosed", missing: true }, { tab: { id: 1 } }), /missing=composer$/]]) {
    const c = await worker();
    await c.load(WRITE);
    await c.move(FEED);
    const update = c.tabs.update;
    c.tabs.update = async (...args) => { c.tabs.update = update; await update(...args); await c.tick(FEED); };
    await leave(c);
    await settle(15);
    assert.match(at(c), expected);
    await c.load(FEED);
    assert.equal(lockedFor(c), FEED, "and the feed is locked again");
  }
});

test("only a publish that went through shows Posted, and only in No-feed mode", async () => {
  const c = await worker();
  await c.load("https://www.instagram.com/duolingo/");
  await c.publish({ statusCode: 202 }); // "not ready yet"
  await c.publish({ method: "GET" });
  assert.equal(at(c), "https://www.instagram.com/duolingo/");
  const off = await worker({ settings: {} });
  await off.load(WRITE);
  await off.publish();
  assert.equal(at(off), WRITE);
});

test("Strict Mode lets LinkedIn's switch go off but not on", async () => {
  const strict = { remoteStrict: { protecting: true, since: 1, platforms: ["android"] } };
  const off = await worker({ settings: {}, ...strict });
  await assert.rejects(off.message({ type: "saveSettings", settings: { linkedinResearch: true } }), /No-feed mode can't be turned on/);
  const on = await worker(strict);
  assert.equal((await on.message({ type: "saveSettings", settings: { linkedinResearch: false } })).settings.linkedinResearch, false);
  await assert.rejects(on.message({ type: "saveSettings", settings: { linkedinResearch: true } }), /No-feed mode can't be turned on/);
});

test("a Scheduled Block locks profiles and the composer too", async () => {
  const c = await worker({ rules: [makeRule(earnRule({ type: "ScheduledBlock", blockedDomains: ["linkedin.com"] }))] });
  for (const url of ["https://www.linkedin.com/in/me/", WRITE]) {
    await c.load(url);
    assert.equal(lockedFor(c), url);
  }
});
