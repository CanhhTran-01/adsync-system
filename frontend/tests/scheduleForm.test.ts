import assert from "node:assert/strict";
import { test } from "node:test";
import { parseScheduleForm } from "../src/features/schedules/scheduleForm.ts";

process.env.TZ = "Asia/Ho_Chi_Minh";

test("sends the selected campaigns and dates in UTC", () => {
  assert.deepEqual(parseScheduleForm(["campaign-a", "campaign-b"], {
    startAt: "2026-12-16T16:30", endAt: "2026-12-17T07:00",
  }), {
    input: {
      campaignIds: ["campaign-a", "campaign-b"],
      startAt: "2026-12-16T09:30:00.000Z",
      endAt: "2026-12-17T00:00:00.000Z",
    },
  });
});

test("requires campaigns and valid date bounds", () => {
  const result = parseScheduleForm([], { startAt: "", endAt: "invalid" });
  assert.deepEqual(Object.keys(result.errors ?? {}).sort(), ["campaignIds", "endAt", "startAt"]);
});

test("rejects equal and reversed bounds", () => {
  for (const endAt of ["2026-12-16T18:30", "2026-12-16T18:29"]) {
    assert.ok(parseScheduleForm(["campaign-a"], { startAt: "2026-12-16T18:30", endAt }).errors?.endAt);
  }
});
