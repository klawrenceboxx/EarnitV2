import { test } from "node:test";
import assert from "node:assert/strict";
import { server, chrome, rule, phonePush } from "./helpers/fakeSyncServer.js";

async function syncedThenSignedOut() {
  const srv = server();
  phonePush(srv, rule("r1", ["youtube.com"]), Date.now() - 600_000);
  const c = chrome(srv);
  await c.sync.syncNow();
  await c.sync.signOut();
  return { srv, c };
}

test("signing back in takes edits made elsewhere while signed out", async () => {
  const { srv, c } = await syncedThenSignedOut();
  phonePush(srv, rule("r1", ["youtube.com", "tiktok.com"]), Date.now() - 1000); // edited on the phone meanwhile
  await c.sync.verifyCode("a@b.c", "123456");
  assert.deepEqual(srv.rule("r1").payload.blockedDomains, ["tiktok.com", "youtube.com"], "the stale copy must not replace the newer edit");
  assert.deepEqual(c.state.rules[0].blockedDomains, ["tiktok.com", "youtube.com"]);
});

test("signing back in does not bring back a rule deleted elsewhere", async () => {
  const { srv, c } = await syncedThenSignedOut();
  phonePush(srv, { id: "r1" }, Date.now() - 1000, true);
  await c.sync.verifyCode("a@b.c", "123456");
  assert.equal(srv.rule("r1").deleted, true);
  assert.equal(c.state.rules.length, 0);
});
