import { ApiRequestError, isCount, isPage, isRecord, requestApi } from "../../api/request";
import type { ApiPage } from "../../api/request";

export const scheduleStatuses = {
  DRAFT: "Bản nháp", APPROVED: "Đã duyệt", PUBLISHED: "Đã phát hành", SUPERSEDED: "Đã thay thế",
} as const;

export interface ScheduleVersion {
  scheduleVersionId: string;
  versionNumber: number;
  status: keyof typeof scheduleStatuses;
  solverScore: string | null;
  createdAt: string;
}

type PlaybackTarget = { deviceId: string; campaignId: string; playlistId: string; mediaId: string };

export interface ScheduleEntry extends PlaybackTarget {
  scheduleEntryId: string;
  startAt: string;
  endAt: string;
  status: "PLANNED";
  overlapsOtherDevice?: boolean;
}

export interface UnassignedPlayback extends PlaybackTarget {
  playlistItemId: string;
  durationSeconds: number;
}

export interface ScheduleDetail extends ScheduleVersion {
  approvedAt?: string;
  publishedAt?: string;
  entries: ScheduleEntry[];
  unassigned?: UnassignedPlayback[];
}

export interface OptimizeRequest {
  campaignIds: string[];
  startAt: string;
  endAt: string;
}

export type ScheduleCommand = { deviceId: string; commandId: string };
export type SchedulePublication = {
  scheduleVersionId: string;
  status: "PUBLISHED";
  publishedAt: string;
  commands: ScheduleCommand[];
};
type ScheduleApproval = { scheduleVersionId: string; status: "APPROVED"; approvedAt: string };

const path = "/api/v1/schedules";
const versionPath = (id: string) => `${path}/${encodeURIComponent(id)}`;

export function requestSchedules(token: string, page: number, signal: AbortSignal, size = 12) {
  return requestApi("schedule versions", `${path}?page=${page}&size=${size}`, token,
    (body): body is ApiPage<ScheduleVersion> => isPage(body, isScheduleVersion), { signal });
}

export function requestSchedule(token: string, id: string, signal: AbortSignal) {
  return requestApi("schedule detail", versionPath(id), token, isScheduleDetail, { signal });
}

export function optimizeSchedule(token: string, input: OptimizeRequest, signal: AbortSignal) {
  return requestApi("optimize schedule", `${path}/optimize`, token, isScheduleDetail,
    { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(input), signal });
}

export function approveSchedule(token: string, id: string, signal: AbortSignal) {
  return requestApi("approve schedule", `${versionPath(id)}/approve`, token, isApproval, { method: "POST", signal });
}

export function publishSchedule(token: string, id: string, signal: AbortSignal) {
  return requestApi("publish schedule", `${versionPath(id)}/publish`, token, isPublication,
    { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ confirmed: true }), signal });
}

function isDate(value: unknown): value is string {
  return typeof value === "string" && Number.isFinite(Date.parse(value));
}

function isScheduleVersion(value: unknown): value is ScheduleVersion {
  return isRecord(value) && typeof value.scheduleVersionId === "string" && isCount(value.versionNumber)
    && typeof value.status === "string" && Object.hasOwn(scheduleStatuses, value.status)
    && (value.solverScore === null || typeof value.solverScore === "string") && isDate(value.createdAt);
}

function isPlaybackTarget(value: unknown): value is PlaybackTarget & Record<string, unknown> {
  return isRecord(value) && typeof value.deviceId === "string" && typeof value.campaignId === "string"
    && typeof value.playlistId === "string" && typeof value.mediaId === "string";
}

function isEntry(value: unknown): value is ScheduleEntry {
  return isPlaybackTarget(value) && typeof value.scheduleEntryId === "string"
    && isDate(value.startAt) && isDate(value.endAt) && value.status === "PLANNED"
    && (value.overlapsOtherDevice === undefined || typeof value.overlapsOtherDevice === "boolean");
}

export function isUnassigned(value: unknown): value is UnassignedPlayback {
  return isPlaybackTarget(value) && typeof value.playlistItemId === "string" && isCount(value.durationSeconds);
}

function isScheduleDetail(value: unknown): value is ScheduleDetail {
  if (!isRecord(value)) return false;
  const { entries, unassigned, approvedAt, publishedAt } = value;
  return isScheduleVersion(value) && Array.isArray(entries) && entries.every(isEntry)
    && (unassigned === undefined || (Array.isArray(unassigned) && unassigned.every(isUnassigned)))
    && (approvedAt === undefined || isDate(approvedAt)) && (publishedAt === undefined || isDate(publishedAt));
}

function isApproval(value: unknown): value is ScheduleApproval {
  return isRecord(value) && typeof value.scheduleVersionId === "string"
    && value.status === "APPROVED" && isDate(value.approvedAt);
}

function isPublication(value: unknown): value is SchedulePublication {
  return isRecord(value) && typeof value.scheduleVersionId === "string"
    && value.status === "PUBLISHED" && isDate(value.publishedAt)
    && Array.isArray(value.commands) && value.commands.every((command: unknown) =>
      isRecord(command) && typeof command.deviceId === "string" && typeof command.commandId === "string");
}

const errors: Record<string, string> = {
  AI_PROVIDER_UNAVAILABLE: "Không kết nối được dịch vụ AI. Hãy thử lại.",
  AI_INVALID_RESPONSE: "AI chưa đọc được yêu cầu này. Hãy ghi rõ chiến dịch và giờ phát rồi thử lại.",
  AI_STREAM_INTERRUPTED: "Kết nối xem trước bị gián đoạn. Hãy thử lại nếu bạn chưa nhận được kết quả.",
  AI_SCHEDULING_SESSION_NOT_FOUND: "Phiên lập lịch này không còn trong lịch sử.",
  AI_SCHEDULING_ALREADY_CONFIRMED: "Phiên này đã có bản nháp. Mở lại phiên để xem bản nháp đã tạo.",
  NETWORK_ERROR: "Không kết nối được AdSync. Kiểm tra kết nối rồi thử lại.",
  CAMPAIGN_NOT_FOUND: "Có chiến dịch không còn khả dụng. Hãy mở lại danh sách và cập nhật lựa chọn.",
  DEVICE_NOT_FOUND: "Có thiết bị không còn được gán cho bạn. Hãy kiểm tra thiết bị của chiến dịch.",
  MEDIA_NOT_READY: "Có media chưa sẵn sàng. Hãy kiểm tra playlist của chiến dịch.",
  SCHEDULE_NOT_FOUND: "Phiên bản lịch không còn khả dụng. Hãy tải lại danh sách.",
  SCHEDULE_EMPTY: "Lịch chưa có lượt phát để gửi. Hãy chạy lại Timefold.",
  SCHEDULE_INPUT_CHANGED: "Chiến dịch, thiết bị hoặc playlist đã thay đổi. Hãy tạo lịch mới.",
  SCHEDULE_NOT_APPROVED: "Hãy tải lại trạng thái phiên bản và duyệt lịch trước khi gửi.",
  SCHEDULE_NOT_DRAFT: "Phiên bản đã đổi trạng thái. Hãy tải lại chi tiết.",
  VALIDATION_ERROR: "Thông tin chưa hợp lệ. Hãy kiểm tra lựa chọn và khoảng thời gian.",
};

export function scheduleError(error: unknown, fallback: string) {
  if (!(error instanceof ApiRequestError)) return fallback;
  if (error.status === 403) return "Tài khoản của bạn không có quyền thực hiện thao tác này.";
  return errors[error.code] ?? fallback;
}
