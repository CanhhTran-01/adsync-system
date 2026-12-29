import { vietnamMidnight } from "../../vietnamTime.ts";

export const reportRanges = [
  { days: 1, label: "Hôm nay" },
  { days: 7, label: "7 ngày qua" },
  { days: 30, label: "30 ngày qua" },
] as const;

export type ReportDays = typeof reportRanges[number]["days"];
export type ReportPeriod = { from: string; to: string };

export function reportPeriods(today: Date, days: ReportDays): ReportPeriod[] {
  const midnight = vietnamMidnight(today);
  const localDay = (offset: number) => new Date(midnight + offset * 86_400_000);
  return Array.from({ length: days }, (_, index) => {
    const offset = index + 1 - days;
    return { from: localDay(offset).toISOString(), to: localDay(offset + 1).toISOString() };
  });
}
