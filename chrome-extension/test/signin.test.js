// Signing in, security checks and "allow this app" stay open under every rule, and only those pages do.
import { test } from "node:test";
import assert from "node:assert/strict";
import { isSignInPage } from "../src/core/signin.js";
import { fakeChrome, startWorker, earnRule, settle } from "./helpers/fakeChrome.js";
import { todayKey, makeRule, ruleSignature, emptyEntry } from "../src/core/rules.js";

const SIGN_IN = [
  "https://www.linkedin.com/login", "https://www.linkedin.com/login/fr", "https://www.linkedin.com/uas/login?session_redirect=%2Foauth%2Fv2%2Flogin-success",
  "https://www.linkedin.com/checkpoint/lg/login-submit", "https://www.linkedin.com/checkpoint/challenge/AgF1/", "https://www.linkedin.com/checkpoint/challengesV2/AgF1",
  "https://www.linkedin.com/oauth/v2/authorization?client_id=x", "https://www.linkedin.com/oauth/v2/login-success?app_id=1", "https://linkedin.com/oauth/v2/authorization",
  "https://www.instagram.com/accounts/login/?next=x", "https://www.instagram.com/accounts/login/two_factor?next=x", "https://www.instagram.com/accounts/onetap/?next=x",
  "https://www.instagram.com/challenge/action/AX/", "https://www.instagram.com/auth_platform/codeentry/?apc=x", "https://www.instagram.com/oauth/authorize?client_id=x",
  "https://www.instagram.com/consent/?flow=x", "https://api.instagram.com/oauth/authorize?client_id=x",
  "https://www.facebook.com/login.php?next=x", "https://www.facebook.com/login/", "https://www.facebook.com/login/device-based/regular/login/", "https://www.facebook.com/checkpoint/?next=x",
  "https://www.facebook.com/two_step_verification/two_factor/?x=1", "https://www.facebook.com/dialog/oauth?client_id=x", "https://www.facebook.com/v21.0/dialog/oauth?client_id=x",
  "https://www.facebook.com/privacy/consent/gdp/?params=x", "https://m.facebook.com/login.php", "https://business.facebook.com/business/loginpage/?next=x",
];
const NOT_SIGN_IN = [
  "https://www.linkedin.com/", "https://www.linkedin.com/feed/", "https://www.linkedin.com/feed/?next=/login", "https://www.linkedin.com/feed/#/login", "https://www.linkedin.com/login/../feed/",
  "https://www.linkedin.com//feed/", "https://www.linkedin.com/oauth/", "https://www.linkedin.com/in/login/", "https://www.linkedin.com/mypreferences/d/categories/account",
  "https://www.instagram.com/", "https://www.instagram.com/accounts/edit/", "https://www.instagram.com/accounts/activity/", "https://www.instagram.com/oauth/", "https://www.instagram.com/reels/",
  "https://www.instagram.com/challenger/", "https://www.instagram.com/login/", "https://www.instagram.com/accounts/login/../../reels/",
  "https://www.facebook.com/", "https://www.facebook.com/home.php", "https://www.facebook.com/dialog/share", "https://www.facebook.com/dialog/feed", "https://www.facebook.com/privacy/", "https://www.facebook.com/watch/",
  "https://www.facebook.com/loginpage", "https://evil.com/login", "https://www.linkedin.com.evil.com/login", "https://www.youtube.com/signin", "https://www.reddit.com/login", "nonsense",
];

test("only sign-in, security-check and allow-this-app pages count", () => {
  for (const url of SIGN_IN) assert.equal(isSignInPage(url), true, url);
  for (const url of NOT_SIGN_IN) assert.equal(isSignInPage(url), false, url);
});

const DOMAINS = ["linkedin.com", "instagram.com", "facebook.com"];
/** Loads each address in a tab of its own: once on its way there, and once from the page itself, as after a server's redirect. */
async function blocked(c, urls) {
  const out = [];
  for (const [i, url] of urls.entries()) {
    const id = i + 1;
    c._tabs.push({ id, url });
    c.webNavigation.onBeforeNavigate.fire({ tabId: id, frameId: 0, url });
    const answer = await c.message({ type: "tick", url, elapsedMs: 5000 }, { tab: { id } });
    await settle(5);
    if (c.calls.updates.some((u) => u.id === id) || !answer.allowed) out.push(url);
  }
  return out;
}

for (const [name, over, extra] of [
  ["out of Reward Time", { type: "EarnRewardTime" }],
  ["a Scheduled Block", { type: "ScheduledBlock" }],
  ["an unanswered daily commitment", { type: "CompleteToUnlock", requirements: [{ domain: "duolingo.com", requiredSeconds: 60 }], requiresDailyCommitment: true }],
  ["a Scheduled Block with Strict Mode and No-feed mode on", { type: "ScheduledBlock" }, {
    settings: { instagramResearch: true, youtubeResearch: true, linkedinResearch: true }, remoteStrict: { protecting: true, since: 1, platforms: ["android"] },
  }],
]) {
  test(`${name}: signing in works, the sites themselves stay locked`, async () => {
    const c = await startWorker(fakeChrome({ local: { rules: [earnRule({ blockedDomains: DOMAINS, ...over })], ...extra } }));
    assert.deepEqual(await blocked(c, SIGN_IN), []);
    const feeds = ["https://www.linkedin.com/feed/", "https://www.instagram.com/", "https://www.facebook.com/"];
    assert.deepEqual(await blocked(c, feeds), feeds);
  });
}

test("the feed locks when a sign-in page leads on to it", async () => {
  const c = await startWorker(fakeChrome({ local: { rules: [earnRule({ blockedDomains: DOMAINS })] }, tabs: [{ id: 1, url: "" }] }));
  c.webNavigation.onBeforeNavigate.fire({ tabId: 1, frameId: 0, url: "https://www.linkedin.com/uas/login?session_redirect=%2Ffeed%2F" });
  await settle();
  assert.deepEqual(c.calls.updates, []);
  await c.message({ type: "tick", url: "https://www.linkedin.com/feed/", elapsedMs: 0 }, { tab: { id: 1 } }); // a server redirect: only the page reports it
  c.webNavigation.onHistoryStateUpdated.fire({ tabId: 1, frameId: 0, url: "https://www.instagram.com/" }); // Instagram moves on inside the page
  await settle();
  assert.deepEqual(c.calls.updates.map((u) => new URL(u.url).searchParams.get("url")), ["https://www.linkedin.com/feed/", "https://www.instagram.com/"]);
});

test("signing in doesn't spend Reward Time", async () => {
  const rule = makeRule(earnRule({ blockedDomains: DOMAINS }));
  const entry = { ...emptyEntry(todayKey(), ruleSignature(rule)), bonusIssuedSeconds: 600 };
  const c = await startWorker(fakeChrome({ local: { rules: [rule], ledger: { e: entry } } }));
  const signIn = await c.message({ type: "tick", url: "https://www.facebook.com/login.php", elapsedMs: 5000 }, { tab: { id: 1 } });
  assert.equal(signIn.remainingSeconds, null, "no countdown either");
  assert.equal(c._local.ledger.e.rewardConsumedSeconds, 0);
  await c.message({ type: "tick", url: "https://www.facebook.com/", elapsedMs: 5000 }, { tab: { id: 1 } });
  assert.equal(c._local.ledger.e.rewardConsumedSeconds, 5);
});
