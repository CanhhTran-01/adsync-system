import assert from "node:assert/strict";
import { test } from "node:test";
import type { Campaign } from "../src/features/campaigns/api.ts";
import { campaignChanges, campaignFormErrors, campaignValues, initialCampaignForm } from "../src/features/campaigns/campaignForm.ts";

const form = {
  ...initialCampaignForm(), playlistId: "playlist-id", name: "Quảng cáo sảnh",
  startAt: "2026-12-18T09:00", endAt: "2026-12-18T10:00", priority: "-1",
};

test("validates the full nonnegative PostgreSQL BIGINT range without rounding", () => {
  const maximum = { ...form, targetPlayCount: "9223372036854775807" };

  assert.deepEqual(campaignFormErrors(maximum), {});
  assert.equal(campaignValues(maximum).targetPlayCount, 9_223_372_036_854_775_807n);
  assert.ok(campaignFormErrors({ ...maximum, targetPlayCount: "9223372036854775808" }).targetPlayCount);
});

test("edits only modified fields and can explicitly clear optional values", () => {
  const campaign: Campaign = {
    ...campaignValues(form), campaignId: "campaign-id", ownerUserId: "owner-id", status: "DRAFT",
    startAt: "2026-12-18T09:00:00.123456Z", endAt: "2026-12-18T10:00:00.654321Z",
    description: "Bản mô tả", targetPlayCount: 12n,
    createdAt: "2026-12-15T00:00:00Z", updatedAt: "2026-12-15T00:00:00Z",
  };
  const initial = initialCampaignForm(campaign);
  const edited = { ...initial, name: " Bản nháp mới ", description: "", targetPlayCount: "" };

  assert.deepEqual(campaignChanges(edited, initial), { name: "Bản nháp mới", description: null, targetPlayCount: null });
});

test("reports an invalid date window and an out-of-range priority", () => {
  const invalid = { ...form, endAt: form.startAt, priority: "2147483648" };

  assert.deepEqual(Object.keys(campaignFormErrors(invalid)), ["endAt", "priority"]);
});

test("validates a single changed date against the stored instant at microsecond precision", () => {
  const campaign: Campaign = {
    ...campaignValues(form), campaignId: "campaign-id", ownerUserId: "owner-id", status: "DRAFT",
    startAt: "2026-12-18T09:00:00.000001Z", endAt: "2026-12-18T10:00:00.000001Z",
    createdAt: "2026-12-15T00:00:00Z", updatedAt: "2026-12-15T00:00:00Z",
  };
  const initial = initialCampaignForm(campaign);

  assert.ok(campaignFormErrors({ ...initial, endAt: initial.startAt }, campaign).endAt);
  assert.deepEqual(campaignFormErrors({ ...initial, startAt: initial.endAt }, campaign), {});

  const wholeSecondEnd = { ...campaign, endAt: "2026-12-18T10:00:00Z" };
  assert.ok(campaignFormErrors({ ...initial, startAt: initial.endAt }, wholeSecondEnd).endAt);
});
