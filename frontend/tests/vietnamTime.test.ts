import assert from "node:assert/strict";
import { test } from "node:test";
import { parseVietnamTime, vietnamFormatter, vietnamInput } from "../src/vietnamTime.ts";

process.env.TZ = "America/Los_Angeles";

test("Vietnamese input and display agree at midnight across the year boundary", () => {
  const instant = parseVietnamTime("2027-01-01T00:00:03");
  assert.equal(instant.toISOString(), "2026-12-31T17:00:03.000Z");
  assert.equal(vietnamInput(instant), "2027-01-01T00:00:03");
  const clock = vietnamFormatter({ timeStyle: "medium", hourCycle: "h23" });
  assert.equal(clock.format(instant), "00:00:03");
});

test("never shifts an API timestamp twice or rolls a nonexistent date forward", () => {
  assert.equal(parseVietnamTime("2026-12-31T17:00:03Z").toISOString(), "2026-12-31T17:00:03.000Z");
  assert.equal(parseVietnamTime("2027-01-01T00:00:03+07:00").toISOString(), "2026-12-31T17:00:03.000Z");
  assert.ok(Number.isNaN(parseVietnamTime("2026-02-29T00:00").getTime()));
});
