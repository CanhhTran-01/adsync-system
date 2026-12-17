import assert from "node:assert/strict";
import { test } from "node:test";
import { assessSchedule } from "../src/features/schedules/scheduleAssessment.ts";

test("describes a feasible schedule in plain language", () => {
  assert.deepEqual(assessSchedule("0hard/0soft", 3), { label: "Lịch hợp lệ" });
  assert.deepEqual(assessSchedule("0hard / -4294967297soft", 3), {
    label: "Lịch hợp lệ",
    note: "Một số tiêu chí tối ưu chưa đạt.",
  });
});

test("distinguishes a schedule requiring review from a feasible one", () => {
  for (const score of ["-1hard/0soft", "-1init/0hard/0soft"]) {
    assert.deepEqual(assessSchedule(score, 3), { label: "Lịch cần xem lại" });
  }
});

test("reports empty schedules before interpreting their score", () => {
  assert.deepEqual(assessSchedule("0hard/0soft", 0), { label: "Chưa có lượt phát" });
});

test("treats missing or unreadable scores as unavailable", () => {
  for (const score of [null, "", "0hard/0medium/0soft"]) {
    assert.deepEqual(assessSchedule(score, 3), { label: "Chưa có đánh giá" });
  }
});
