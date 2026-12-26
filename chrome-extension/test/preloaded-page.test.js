// Chrome preloads a likely next page in the background of the current tab. It must not replace the tab in use.
import { test } from "node:test";
import assert from "node:assert/strict";
import { fakeChrome, startWorker, earnRule, settle } from "./helpers/fakeChrome.js";
test("a blocked page Chrome only preloads leaves the current tab alone", async () => {
  const c = await startWorker(fakeChrome({ local: { rules: [earnRule()] } }));
  await c.message({ type: "tick", url: "https://www.youtube.com/", elapsedMs: 0 }, { tab: { id: 7 }, frameId: 9, documentLifecycle: "prerender" });
  await settle();
  assert.deepEqual(c.calls.updates, []);
});
