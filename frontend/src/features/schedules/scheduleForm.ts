type ScheduleFields = { startAt: string; endAt: string };
export type ScheduleErrors = Partial<Record<keyof ScheduleFields | "campaignIds", string>>;

export function parseScheduleForm(campaignIds: string[], fields: ScheduleFields) {
  const start = new Date(fields.startAt);
  const end = new Date(fields.endAt);
  const errors: ScheduleErrors = {};
  if (campaignIds.length === 0) errors.campaignIds = "Chọn ít nhất một chiến dịch.";
  if (!Number.isFinite(start.getTime())) errors.startAt = "Chọn thời điểm bắt đầu.";
  if (!Number.isFinite(end.getTime())) errors.endAt = "Chọn thời điểm kết thúc.";
  if (end <= start) errors.endAt = "Thời điểm kết thúc phải sau thời điểm bắt đầu.";
  if (Object.keys(errors).length > 0) return { errors } as const;
  return { input: { campaignIds, startAt: start.toISOString(), endAt: end.toISOString() } } as const;
}
