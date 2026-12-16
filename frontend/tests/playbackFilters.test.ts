import assert from "node:assert/strict";
import { test } from "node:test";
import { parsePlaybackDateFilters } from "../src/features/playback-logs/filters.ts";

process.env.TZ = "Asia/Ho_Chi_Minh";

test("converts the browser time window to UTC", () => {
  assert.deepEqual(parsePlaybackDateFilters({
    from: "2026-12-16T17:00", to: "2026-12-16T18:30:15",
  }), {
    range: { from: "2026-12-16T10:00:00.000Z", to: "2026-12-16T11:30:15.000Z" },
  });
});

test("leaves omitted bounds unset and accepts either bound alone", () => {
  assert.deepEqual(parsePlaybackDateFilters({ from: "", to: "" }), {
    range: { from: undefined, to: undefined },
  });
  assert.deepEqual(parsePlaybackDateFilters({ from: "", to: "2026-12-16T18:30" }), {
    range: { from: undefined, to: "2026-12-16T11:30:00.000Z" },
  });
});

test("rejects invalid, equal, and reversed bounds", () => {
  assert.ok(parsePlaybackDateFilters({ from: "invalid", to: "" }).errors?.from);
  for (const to of ["2026-12-16T17:00", "2026-12-16T16:59"]) {
    assert.ok(parsePlaybackDateFilters({ from: "2026-12-16T17:00", to }).errors?.to);
  }
});
