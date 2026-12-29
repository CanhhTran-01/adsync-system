import { parseVietnamTime } from "../../vietnamTime.ts";

export type PlaybackDateFields = { from: string; to: string };
export type PlaybackDateErrors = Partial<Record<keyof PlaybackDateFields, string>>;

export function parsePlaybackDateFilters(fields: PlaybackDateFields) {
  const from = fields.from ? parseVietnamTime(fields.from) : undefined;
  const to = fields.to ? parseVietnamTime(fields.to) : undefined;
  const errors: PlaybackDateErrors = {};

  if (from && !Number.isFinite(from.getTime())) errors.from = "Chọn thời điểm bắt đầu hợp lệ.";
  if (to && !Number.isFinite(to.getTime())) errors.to = "Chọn thời điểm kết thúc hợp lệ.";
  if (from && to && to.getTime() <= from.getTime()) {
    errors.to = "Thời điểm đến phải sau thời điểm từ.";
  }
  if (errors.from || errors.to) return { errors } as const;
  return { range: { from: from?.toISOString(), to: to?.toISOString() } } as const;
}
