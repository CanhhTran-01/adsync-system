import { ApiRequestError, isPage, isRecord, requestApi } from "../../api/request";
import type { ApiPage } from "../../api/request";

export interface CampaignValues {
  playlistId: string;
  name: string;
  description: string | null;
  startAt: string;
  endAt: string;
  priority: number;
  targetPlayCount: bigint | null;
}

export interface Campaign extends CampaignValues {
  campaignId: string;
  ownerUserId: string;
  status: "DRAFT";
  createdAt: string;
  updatedAt: string;
}

export interface CampaignDetail {
  campaign: Campaign;
  deviceIds: string[];
}

type CampaignDevices = { campaignId: string; deviceIds: string[] };
const path = "/api/v1/campaigns";
const jsonHeaders = { "Content-Type": "application/json" };

function campaignPath(id: string) {
  return `${path}/${encodeURIComponent(id)}`;
}

export function requestCampaigns(token: string, page: number, signal: AbortSignal) {
  const query = new URLSearchParams({ page: String(page), size: "20" });
  return requestApi("campaign list", `${path}?${query}`, token,
    (body): body is ApiPage<Campaign> => isPage(body, isCampaign), { signal }, readCampaignBody);
}

export function requestCampaign(token: string, id: string, signal: AbortSignal) {
  return requestApi("campaign detail", campaignPath(id), token, isCampaignDetail, { signal }, readCampaignBody);
}

export function createCampaign(token: string, values: CampaignValues, signal: AbortSignal) {
  return requestApi("campaign create", path, token, isCampaign, {
    method: "POST", headers: jsonHeaders, body: campaignJson(values), signal,
  }, readCampaignBody);
}

export function updateCampaign(token: string, id: string, changes: Partial<CampaignValues>, signal: AbortSignal) {
  return requestApi("campaign update", campaignPath(id), token, isCampaign, {
    method: "PATCH", headers: jsonHeaders, body: campaignJson(changes), signal,
  }, readCampaignBody);
}

export function replaceCampaignDevices(token: string, id: string, deviceIds: string[], signal: AbortSignal) {
  return requestApi("campaign targets", `${campaignPath(id)}/devices`, token, isCampaignDevices, {
    method: "PUT", headers: jsonHeaders, body: JSON.stringify({ deviceIds }), signal,
  });
}

export function deleteCampaign(token: string, id: string, signal: AbortSignal) {
  return requestApi("campaign delete", campaignPath(id), token,
    (body, status): body is null => status === 204 && body === null, { method: "DELETE", signal });
}

function isCampaign(body: unknown): body is Campaign {
  return isRecord(body) && typeof body.campaignId === "string" && typeof body.ownerUserId === "string"
    && typeof body.playlistId === "string" && typeof body.name === "string"
    && (body.description === null || typeof body.description === "string")
    && isTimestamp(body.startAt) && isTimestamp(body.endAt) && isTimestamp(body.createdAt) && isTimestamp(body.updatedAt)
    && typeof body.priority === "number" && Number.isInteger(body.priority) && body.status === "DRAFT"
    && (body.targetPlayCount === null || (typeof body.targetPlayCount === "bigint" && body.targetPlayCount >= 0n));
}

async function readCampaignBody(response: Response): Promise<unknown> {
  // Đọc chữ số gốc để giữ chính xác giá trị BIGINT vượt giới hạn của number.
  return JSON.parse(await response.text(), (key, value: unknown, context?: { source: string }) => {
    if (key !== "targetPlayCount" || typeof value !== "number") return value;
    if (context && /^\d+$/.test(context.source)) return BigInt(context.source);
    return Number.isSafeInteger(value) && value >= 0 ? BigInt(value) : value;
  });
}

function campaignJson(values: Partial<CampaignValues>) {
  const { targetPlayCount, ...fields } = values;
  const json = JSON.stringify(fields);
  if (targetPlayCount === undefined) return json;
  const separator = json === "{}" ? "" : ",";
  return `${json.slice(0, -1)}${separator}"targetPlayCount":${targetPlayCount ?? "null"}}`;
}

function isTimestamp(value: unknown): value is string {
  return typeof value === "string" && Number.isFinite(Date.parse(value));
}

function isDeviceIds(value: unknown): value is string[] {
  return Array.isArray(value) && value.every((id) => typeof id === "string");
}

function isCampaignDetail(body: unknown): body is CampaignDetail {
  return isRecord(body) && isCampaign(body.campaign) && isDeviceIds(body.deviceIds);
}

function isCampaignDevices(body: unknown): body is CampaignDevices {
  return isRecord(body) && typeof body.campaignId === "string" && isDeviceIds(body.deviceIds);
}

const errors: Record<string, string> = {
  NETWORK_ERROR: "Không kết nối được AdSync. Kiểm tra kết nối rồi thử lại.",
  CAMPAIGN_NOT_FOUND: "Chiến dịch này không còn khả dụng. Hãy tải lại danh sách.",
  CAMPAIGN_NOT_DRAFT: "Chiến dịch đã rời trạng thái nháp. Hãy tải lại chi tiết.",
  PLAYLIST_NOT_FOUND: "Playlist đã chọn không còn tồn tại. Hãy chọn playlist khác.",
  INVALID_CAMPAIGN_WINDOW: "Thời điểm kết thúc phải sau thời điểm bắt đầu.",
  DEVICE_NOT_APPROVED: "Có thiết bị chưa được duyệt. Hãy kiểm tra danh sách và thử lại.",
  DEVICE_NOT_FOUND: "Có thiết bị không còn được gán cho bạn. Hãy kiểm tra và bỏ thiết bị đó khỏi lựa chọn.",
  VALIDATION_ERROR: "Thông tin chưa hợp lệ. Hãy kiểm tra các trường và thử lại.",
};

export function campaignErrorMessage(error: unknown, fallback: string) {
  if (!(error instanceof ApiRequestError)) return fallback;
  return errors[error.code] ?? (error.status === 403 ? "Tài khoản của bạn không có quyền thực hiện thao tác này." : fallback);
}
