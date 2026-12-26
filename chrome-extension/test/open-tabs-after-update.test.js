// After an update (or a first install) tabs that are already open have no working content script.
import { test } from "node:test";
import assert from "node:assert/strict";
import { fakeChrome, startWorker, earnRule, settle, startPage } from "./helpers/fakeChrome.js";
for (const reason of ["update", "install"]) {
  test(`${reason}: open tabs get a working content script again`, async () => {
    const c = await startWorker(fakeChrome({ local: { rules: [earnRule()] }, tabs: [{ id: 1, url: "https://www.youtube.com/watch?v=a" }, { id: 2, url: "https://www.duolingo.com/" }] }));
    c.runtime.onInstalled.fire({ reason });
    await settle();
    assert.deepEqual([...new Set([...c.calls.injected, ...c.calls.reloads])].sort(), [1, 2]);
  });
}

test("putting the script back never makes one tab count twice", async () => {
  const once = startPage({ reply: () => ({ allowed: true }) });
  const twice = startPage({ reply: () => ({ allowed: true }) });
  twice.inject();
  await once.advance(60_000);
  await twice.advance(60_000);
  assert.ok(once.charged() >= 50);
  assert.equal(twice.charged(), once.charged());
});
