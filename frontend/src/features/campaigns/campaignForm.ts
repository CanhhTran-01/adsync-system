import type { Campaign, CampaignValues } from "./api";
import { parseVietnamTime, vietnamInput } from "../../vietnamTime.ts";

export type CampaignField = keyof CampaignValues;
export type CampaignForm = Record<CampaignField, string>;
export type CampaignErrors = Partial<Record<CampaignField, string>>;
const maxPlayCount = 9_223_372_036_854_775_807n;

export function localDateTime(timestamp: string) {
  const local = vietnamInput(new Date(timestamp));
  return local.endsWith(":00") ? local.slice(0, 16) : local;
}

function subMillisecondMicros(timestamp: string) {
  const fraction = /\.\d{3}(\d{1,3})\d*(?:Z|[+-]\d{2}:\d{2})$/.exec(timestamp)?.[1];
  return Number(fraction?.padEnd(3, "0") ?? 0);
}

export function initialCampaignForm(campaign?: Campaign): CampaignForm {
  return {
    playlistId: campaign?.playlistId ?? "",
    name: campaign?.name ?? "",
    description: campaign?.description ?? "",
    startAt: campaign ? localDateTime(campaign.startAt) : "",
    endAt: campaign ? localDateTime(campaign.endAt) : "",
    priority: String(campaign?.priority ?? 1),
    targetPlayCount: campaign?.targetPlayCount?.toString() ?? "",
  };
}

export function campaignFormErrors(form: CampaignForm, campaign?: Campaign): CampaignErrors {
  const errors: CampaignErrors = {};
  if (!form.name.trim() || form.name.length > 255) errors.name = "Nhập tên từ 1 đến 255 ký tự.";
  if (!form.playlistId) errors.playlistId = "Chọn playlist cho chiến dịch.";

  // PATCH giữ nguyên phần lẻ của thời điểm mà người dùng chưa sửa.
  const startAt = campaign && form.startAt === localDateTime(campaign.startAt) ? campaign.startAt : form.startAt;
  const endAt = campaign && form.endAt === localDateTime(campaign.endAt) ? campaign.endAt : form.endAt;
  const start = parseVietnamTime(startAt).getTime();
  const end = parseVietnamTime(endAt).getTime();
  if (!Number.isFinite(start)) errors.startAt = "Chọn thời điểm bắt đầu.";
  if (!Number.isFinite(end)) errors.endAt = "Chọn thời điểm kết thúc.";
  if (end < start || (end === start && subMillisecondMicros(endAt) <= subMillisecondMicros(startAt))) {
    errors.endAt = "Thời điểm kết thúc phải sau thời điểm bắt đầu.";
  }

  const priority = Number(form.priority);
  if (!/^-?\d+$/.test(form.priority) || priority < -2_147_483_648 || priority > 2_147_483_647) {
    errors.priority = "Nhập số nguyên từ -2.147.483.648 đến 2.147.483.647.";
  }
  if (form.targetPlayCount && (!/^\d{1,19}$/.test(form.targetPlayCount) || BigInt(form.targetPlayCount) > maxPlayCount)) {
    errors.targetPlayCount = "Nhập số nguyên từ 0 đến 9.223.372.036.854.775.807.";
  }
  return errors;
}

export function campaignValues(form: CampaignForm): CampaignValues {
  return {
    playlistId: form.playlistId,
    name: form.name.trim(),
    description: form.description.trim() || null,
    startAt: parseVietnamTime(form.startAt).toISOString(),
    endAt: parseVietnamTime(form.endAt).toISOString(),
    priority: Number(form.priority),
    targetPlayCount: form.targetPlayCount ? BigInt(form.targetPlayCount) : null,
  };
}

export function campaignChanges(form: CampaignForm, original: CampaignForm) {
  const values = campaignValues(form);
  const changes: Partial<CampaignValues> = {};
  for (const field of Object.keys(form) as CampaignField[]) {
    if (form[field] !== original[field]) Object.assign(changes, { [field]: values[field] });
  }
  return changes;
}
