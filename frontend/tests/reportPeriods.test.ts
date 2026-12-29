import assert from "node:assert/strict";
import { test } from "node:test";
import { loadInBatches } from "../src/api/loadInBatches.ts";
import { reportPeriods } from "../src/features/reports/reportPeriods.ts";

test("includes today on all ranges and joins each day at local midnight", () => {
  process.env.TZ = "Asia/Ho_Chi_Minh";
  const today = new Date("2026-12-16T01:30:00.000Z");
  for (const days of [1, 7, 30] as const) {
    const periods = reportPeriods(today, days);
    assert.equal(periods.length, days);
    assert.deepEqual(periods.at(-1), { from: "2026-12-15T17:00:00.000Z", to: "2026-12-16T17:00:00.000Z" });
    for (let index = 1; index < periods.length; index++) {
      assert.equal(periods[index - 1].to, periods[index].from);
    }
  }
});

test("uses midnight in Vietnam even during daylight saving on the device", () => {
  process.env.TZ = "America/New_York";
  assert.deepEqual(reportPeriods(new Date("2026-03-08T18:00:00.000Z"), 1), [
    { from: "2026-03-08T17:00:00.000Z", to: "2026-03-09T17:00:00.000Z" },
  ]);
});

test("limits concurrent reads and retains the order of the periods", async () => {
  const items = Array.from({ length: 30 }, (_, index) => index);
  let active = 0;
  let peak = 0;
  const result = await loadInBatches(items, new AbortController().signal, async (item) => {
    peak = Math.max(peak, ++active);
    await Promise.resolve();
    active--;
    return item * 2;
  });
  assert.equal(peak, 6);
  assert.deepEqual(result, items.map((item) => item * 2));
});

test("does not start another batch after cancellation", async () => {
  const abort = new AbortController();
  const loaded: number[] = [];
  await assert.rejects(loadInBatches([0, 1, 2, 3], abort.signal, async (item) => {
    loaded.push(item);
    abort.abort();
  }, 2), { name: "AbortError" });
  assert.deepEqual(loaded, [0, 1]);
});
