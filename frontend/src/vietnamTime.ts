export const vietnamTimeZone = "Asia/Ho_Chi_Minh";

export function vietnamFormatter(options: Intl.DateTimeFormatOptions) {
  return new Intl.DateTimeFormat("vi-VN", { ...options, timeZone: vietnamTimeZone });
}

// Ô datetime-local không mang múi giờ. Giữ nguyên những mốc đã có độ lệch từ API.
export function parseVietnamTime(value: string) {
  if (/(?:Z|[+-]\d\d:\d\d)$/i.test(value)) return new Date(value);
  if (!/^\d{4}-\d\d-\d\dT\d\d:\d\d(?::\d\d(?:\.\d+)?)?$/.test(value)) return new Date(NaN);
  const date = new Date(value + "+07:00");
  if (!Number.isFinite(date.getTime()) || !vietnamInput(date).startsWith(value.slice(0, 19))) {
    return new Date(NaN);
  }
  return date;
}

export function vietnamInput(date: Date) {
  return new Date(date.getTime() + 7 * 3_600_000).toISOString().slice(0, 19);
}

export function vietnamMidnight(date: Date) {
  return Date.parse(vietnamInput(date).slice(0, 10) + "T00:00:00+07:00");
}
