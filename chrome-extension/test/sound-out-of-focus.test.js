// A tab playing sound keeps costing Reward Time when Chrome isn't the focused window, the tab is hidden or the screen is locked.
import { test } from "node:test";
import assert from "node:assert/strict";
import { fakeChrome, startWorker, startPage, earnRule, settle } from "./helpers/fakeChrome.js";
import { todayKey, makeRule, ruleSignature, emptyEntry } from "../src/core/rules.js";

const VIDEO = "https://www.youtube.com/watch?v=a";

/** The real worker with `minutes` of Reward Time left. */
async function worker(minutes = 10) {
  const rule = makeRule(earnRule({ earnDomains: ["lichess.org"] }));
  const entry = { ...emptyEntry(todayKey(), ruleSignature(rule)), bonusIssuedSeconds: minutes * 60 };
  return startWorker(fakeChrome({ local: { rules: [rule], ledger: { e: entry } } }));
}
/** The real page script in a tab of that worker. Set `tab.audible` to play or stop sound. */
function open(c, id, url = VIDEO) {
  const tab = { id, url, audible: false };
  c._tabs.push(tab);
  const page = startPage({ url, reply: async (m) => { const res = await c.message(m, { tab: { ...tab } }); await settle(0); return res; } });
  c._pages[id] = page;
  return { tab, page };
}
const lose = async (page, how = "blur") => { page.focus = false; if (how === "visibilitychange") page.visible = false; await page.fire(how); await settle(5); };
/** Time passes on every page together, a second at a time. */
async function pass(seconds, ...pages) { for (let i = 0; i < seconds; i++) { for (const p of pages) await p.advance(1000); await settle(1); } }
const spent = (c) => c._local.ledger.e.rewardConsumedSeconds;
const earned = (c) => c._local.ledger.e.productiveCreditedSeconds;
const near = (actual, expected, why) => assert.ok(Math.abs(actual - expected) <= 5, `${why}: expected about ${expected}, got ${actual}`);

for (const how of ["blur", "visibilitychange"]) {
  test(`a video still playing after ${how} keeps costing time`, async () => {
    const c = await worker();
    const { tab, page } = open(c, 1);
    tab.audible = true;
    await pass(20, page);
    await lose(page, how);
    await pass(60, page);
    near(spent(c), 80, "20 s in front, then 60 s out of focus");
  });
}

test("a locked screen doesn't make sound free", async () => {
  const c = await worker();
  const { tab, page } = open(c, 1);
  tab.audible = true;
  await pass(5, page);
  await lose(page);
  c.idle.state = "locked";
  await pass(30, page);
  near(spent(c), 35, "playing behind a locked screen");
});

test("the site closes when its time runs out while playing out of focus", async () => {
  const c = await worker(1);
  const { tab, page } = open(c, 1);
  tab.audible = true;
  await pass(10, page);
  await lose(page);
  await pass(55, page);
  assert.equal(spent(c), 60);
  assert.match(c.calls.updates[0]?.url || "", /blocked\.html/);
});

test("a tab without sound costs nothing out of focus, and stops costing when its sound stops", async () => {
  const c = await worker();
  const { tab, page } = open(c, 1);
  await pass(10, page);
  await lose(page);
  await pass(60, page);
  near(spent(c), 10, "silent");
  tab.audible = true;
  c.tabs.onUpdated.fire(1, { audible: true }, tab);
  await settle(5);
  await pass(30, page);
  near(spent(c), 40, "sound that starts out of focus");
  tab.audible = false;
  await pass(60, page);
  near(spent(c), 40, "after the sound stops");
});

test("an earn site playing out of focus doesn't earn", async () => {
  const c = await worker();
  const { tab, page } = open(c, 1, "https://lichess.org/video");
  tab.audible = true;
  await pass(10, page);
  await lose(page);
  await pass(60, page);
  page.focus = true;
  await page.fire("focus");
  await pass(10, page);
  near(earned(c), 20, "only the time in front");
});

test("two tabs playing at once cost one second per second", async () => {
  const c = await worker();
  const a = open(c, 1), b = open(c, 2, "https://www.youtube.com/watch?v=b");
  b.page.focus = false;
  a.tab.audible = b.tab.audible = true;
  await b.page.advance(2000); // beats that don't line up
  c.tabs.onUpdated.fire(2, { audible: true }, b.tab);
  await settle(5);
  await pass(60, a.page, b.page);
  near(spent(c), 62, "one in front, one behind");
});
