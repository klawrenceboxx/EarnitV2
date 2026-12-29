import { test } from "node:test";
import assert from "node:assert/strict";
import { server, chrome, rule, phonePush, phoneStrict } from "./helpers/fakeSyncServer.js";

const DAY = 86_400_000;

// A live phone re-sends its row every day. A phone that was wiped, replaced, reinstalled (new device id) or signed
// out never sends "protecting: false", so its last row must not count forever.
test("a phone that stopped reporting 60 days ago no longer locks Chrome", async () => {
  const srv = server();
  phonePush(srv, rule("r1", ["youtube.com"]), Date.now() - 60 * DAY);
  phoneStrict(srv, true, Date.now() - 60 * DAY, "old-phone");
  phoneStrict(srv, false, Date.now() - 1000, "new-phone"); // same person, reinstalled, Strict Mode off
  const c = chrome(srv);
  await c.sync.syncNow();
  assert.equal(c.state.remoteStrict.protecting, false);
});

test("a phone that reported today still locks Chrome", async () => {
  const srv = server();
  phoneStrict(srv, true, Date.now() - 3_600_000);
  const c = chrome(srv);
  await c.sync.syncNow();
  assert.equal(c.state.remoteStrict.protecting, true);
});
