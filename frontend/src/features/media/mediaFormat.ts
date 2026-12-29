import { vietnamFormatter } from "../../vietnamTime.ts";
const numberFormat = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 1 });
const dateFormat = vietnamFormatter({ dateStyle: "short", timeStyle: "short" });

export function formatFileSize(bytes: number) {
  if (bytes >= 1024 ** 3) return `${numberFormat.format(bytes / 1024 ** 3)} GB`;
  if (bytes >= 1024 ** 2) return `${numberFormat.format(bytes / 1024 ** 2)} MB`;
  if (bytes >= 1024) return `${numberFormat.format(bytes / 1024)} KB`;
  return `${numberFormat.format(bytes)} B`;
}

export function formatUploadDate(date: string) {
  return dateFormat.format(new Date(date));
}

export function formatDuration(seconds: number) {
  const hours = Math.floor(seconds / 3600);
  const minutes = Math.floor(seconds / 60) % 60;
  const remainder = seconds % 60;
  const time = `${String(minutes).padStart(2, "0")}:${String(remainder).padStart(2, "0")}`;
  return hours ? `${hours}:${time}` : time;
}
