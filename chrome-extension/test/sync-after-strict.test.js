import { test } from "node:test";
import assert from "node:assert/strict";
import { server, chrome, rule, phonePush, phoneStrict } from "./helpers/fakeSyncServer.js";

// Strict Mode was on (phone). Chrome mirrored it. On the phone: Strict Mode is turned off, then the rule is
// changed. The phone's next sync pushes both. Chrome's next pass must take the edit, not undo it.
async function lockedPair() {
  const srv = server();
  const t0 = Date.now() - 600_000;
  phonePush(srv, rule("r1", ["youtube.com", "reddit.com"]), t0);
  phoneStrict(srv, true, t0);
  const c = chrome(srv);
  await c.sync.syncNow();
  assert.equal(c.state.remoteStrict.protecting, true);
  assert.equal(c.state.rules[0].blockedDomains.length, 2);
  return { srv, c };
}

test("an edit made on the phone after its Strict Mode ended reaches Chrome", async () => {
  const { srv, c } = await lockedPair();
  phonePush(srv, rule("r1", ["youtube.com"]), Date.now() - 1000);
  phoneStrict(srv, false, Date.now() - 900);
  await c.sync.syncNow();
  assert.deepEqual(srv.rule("r1").payload.blockedDomains, ["youtube.com"], "Chrome must not overwrite the phone's edit on the server");
  assert.deepEqual(c.state.rules[0].blockedDomains, ["youtube.com"]);
});

test("a rule deleted on the phone after its Strict Mode ended stays deleted", async () => {
  const { srv, c } = await lockedPair();
  phonePush(srv, { id: "r1" }, Date.now() - 1000, true);
  phoneStrict(srv, false, Date.now() - 900);
  await c.sync.syncNow();
  assert.equal(srv.rule("r1").deleted, true, "Chrome must not bring the deleted rule back on every device");
  assert.equal(c.state.rules.length, 0);
});
