import { ApiRequestError, isPage, isRecord, requestApi } from "../../api/request";
import type { ApiPage } from "../../api/request";
import { requestDevice } from "../devices/api";
import type { Device } from "../devices/api";
import { requestMediaDetail } from "../media/api";

export interface PlaybackLog {
  playbackLogId: string;
  eventId: string;
  deviceId: string;
  mediaId: string | null;
  campaignId: string | null;
  scheduleEntryId: string | null;
  startedAt: string;
  endedAt: string;
  receivedAt: string;
  result: string;
}

export interface PlaybackLogQuery {
  page: number;
  size?: number;
  deviceId?: string;
  from?: string;
  to?: string;
}

export function requestPlaybackLogs(token: string, query: PlaybackLogQuery, signal: AbortSignal) {
  const search = new URLSearchParams({ page: String(query.page), size: String(query.size ?? 20) });
  if (query.deviceId) search.set("deviceId", query.deviceId);
  if (query.from) search.set("from", query.from);
  if (query.to) search.set("to", query.to);
  return requestApi("playback logs", `/api/v1/playback-logs?${search}`, token,
    (body): body is ApiPage<PlaybackLog> => isPage(body, isPlaybackLog), { signal });
}

export interface PlaybackLabels {
  devices: Map<string, Device>;
  media: Map<string, string>;
}

export async function requestPlaybackLabels(
  token: string, items: PlaybackLog[], cache: PlaybackLabels, signal: AbortSignal,
) {
  const deviceIds = new Set(items.map((item) => item.deviceId));
  const mediaIds = new Set(items.flatMap((item) => item.mediaId ? [item.mediaId] : []));
  await Promise.all([
    ...Array.from(deviceIds, (id) => saveLabel(cache.devices, id, signal,
      () => requestDevice(token, id, signal))),
    ...Array.from(mediaIds, (id) => saveLabel(cache.media, id, signal,
      async () => (await requestMediaDetail(token, id, signal)).originalName)),
  ]);
  return cache;
}

async function saveLabel<T>(cache: Map<string, T>, id: string, signal: AbortSignal, load: () => Promise<T>) {
  if (cache.has(id)) return;
  try {
    const value = await load();
    signal.throwIfAborted();
    cache.set(id, value);
  } catch (error) {
    if (signal.aborted || (error instanceof ApiRequestError && error.status === 401)) throw error;
    // Giữ mã định danh trong bảng nếu tên tham chiếu tạm thời không tải được.
  }
}

function isPlaybackLog(value: unknown): value is PlaybackLog {
  return isRecord(value)
    && typeof value.playbackLogId === "string"
    && typeof value.eventId === "string"
    && typeof value.deviceId === "string"
    && isOptionalId(value.mediaId)
    && isOptionalId(value.campaignId)
    && isOptionalId(value.scheduleEntryId)
    && isTimestamp(value.startedAt)
    && isTimestamp(value.endedAt)
    && isTimestamp(value.receivedAt)
    && typeof value.result === "string";
}

function isOptionalId(value: unknown) {
  return value === null || typeof value === "string";
}

function isTimestamp(value: unknown) {
  return typeof value === "string" && Number.isFinite(Date.parse(value));
}

export function playbackLogErrorMessage(error: unknown) {
  if (error instanceof ApiRequestError) {
    if (error.status === 403) return "Tài khoản của bạn không có quyền xem nhật ký phát.";
    if (error.code === "NETWORK_ERROR") return "Không kết nối được AdSync. Kiểm tra kết nối rồi tải lại.";
    if (error.code === "VALIDATION_ERROR") return "Bộ lọc không hợp lệ. Hãy kiểm tra khoảng thời gian.";
  }
  return "Không tải được nhật ký phát. Hãy thử tải lại.";
}
