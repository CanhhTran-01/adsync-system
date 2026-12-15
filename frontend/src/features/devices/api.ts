import { ApiRequestError, isPage, isRecord, requestApi } from "../../api/request";
import type { ApiPage } from "../../api/request";

export interface AvailableDevice {
  deviceId: string;
  deviceCode: string;
  name: string;
}

const mqttProvisioningStatuses = ["NOT_REQUESTED", "PENDING", "PROVISIONED", "FAILED"] as const;
export type MqttProvisioningStatus = typeof mqttProvisioningStatuses[number];

export interface Device extends AvailableDevice {
  operatorUserId: string | null;
  approvalStatus: "PENDING" | "APPROVED" | "REJECTED";
  status: "ONLINE" | "OFFLINE";
  lastSeenAt: string | null;
  mqttProvisioningStatus?: MqttProvisioningStatus;
}

export const commandLabels = {
  PENDING: "Đang chờ gửi lệnh",
  SENT: "Đã gửi, đang chờ thiết bị xác nhận",
  ACKNOWLEDGED: "Thiết bị đã xác nhận phát",
  FAILED: "Thiết bị không phát được nội dung",
  EXPIRED: "Lệnh hết hạn trước khi thiết bị xác nhận",
} as const;

export interface DeviceCommand {
  commandId: string;
  status: keyof typeof commandLabels;
}

type IssuedToken = { deviceId: string; token: string };
export type ReviewDecision = "approve" | "reject";
export type DeviceView = "catalog" | "pending" | "available" | "mine";
export type DeviceListItem = AvailableDevice | Device;

const path = "/api/v1/devices";

export function requestDevices(token: string, view: DeviceView, page: number, signal: AbortSignal) {
  const query = new URLSearchParams({ page: String(page), size: "20" });
  if (view === "pending") query.set("approvalStatus", "PENDING");
  if (view === "available") {
    return requestApi("available devices", `${path}/available?${query}`, token,
      (body): body is ApiPage<AvailableDevice> => isPage(body, isAvailableDevice), { signal });
  }
  return requestDevicePage(token, query, signal);
}

export function requestApprovedDevices(token: string, page: number, signal: AbortSignal) {
  const query = new URLSearchParams({ page: String(page), size: "20", approvalStatus: "APPROVED" });
  return requestDevicePage(token, query, signal);
}

export function requestDevice(token: string, deviceId: string, signal: AbortSignal) {
  return requestApi("device detail", devicePath(deviceId), token, isDevice, { signal });
}

function requestDevicePage(token: string, query: URLSearchParams, signal: AbortSignal) {
  return requestApi("devices", `${path}?${query}`, token,
    (body): body is ApiPage<Device> => isPage(body, isDevice), { signal });
}

export function addDevice(token: string, deviceCode: string, name: string, signal: AbortSignal) {
  return post("add device", `${path}/catalog`, token, { deviceCode, name }, isDevice, signal);
}

export function registerDevice(token: string, deviceId: string, signal: AbortSignal) {
  return post("register device", `${path}/register`, token, { deviceId }, isDevice, signal);
}

export function reviewDevices(token: string, deviceIds: string[], decision: ReviewDecision, signal: AbortSignal) {
  return post("review devices", `${path}/${decision}`, token, { deviceIds },
    (body): body is Device[] => Array.isArray(body) && body.every(isDevice), signal);
}

export function issueDeviceToken(token: string, deviceId: string, signal: AbortSignal) {
  return requestApi("issue device token", `${devicePath(deviceId)}/api-token`, token, isIssuedToken,
    { method: "POST", signal, cache: "no-store" });
}

export function playOnDevice(token: string, deviceId: string, mediaId: string, signal: AbortSignal) {
  return post("play on device", `${devicePath(deviceId)}/commands`, token, { type: "PLAY", mediaId }, isCommand, signal);
}

export function requestCommand(token: string, deviceId: string, commandId: string, signal: AbortSignal) {
  return requestApi("device command", `${devicePath(deviceId)}/commands/${encodeURIComponent(commandId)}`,
    token, isCommand, { signal });
}

function devicePath(deviceId: string) {
  return `${path}/${encodeURIComponent(deviceId)}`;
}

function post<T>(context: string, url: string, token: string, data: unknown,
  validate: (body: unknown) => body is T, signal: AbortSignal) {
  return requestApi(context, url, token, validate, {
    method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(data), signal,
  });
}

function isAvailableDevice(body: unknown): body is AvailableDevice {
  return isRecord(body) && typeof body.deviceId === "string" && typeof body.deviceCode === "string"
    && typeof body.name === "string";
}

function isDevice(body: unknown): body is Device {
  return isRecord(body) && isAvailableDevice(body)
    && (body.operatorUserId === null || typeof body.operatorUserId === "string")
    && (body.approvalStatus === "PENDING" || body.approvalStatus === "APPROVED" || body.approvalStatus === "REJECTED")
    && (body.status === "ONLINE" || body.status === "OFFLINE")
    && (body.lastSeenAt === null || typeof body.lastSeenAt === "string")
    && (body.mqttProvisioningStatus === undefined
      || mqttProvisioningStatuses.some((status) => status === body.mqttProvisioningStatus));
}

function isIssuedToken(body: unknown): body is IssuedToken {
  return isRecord(body) && typeof body.deviceId === "string" && typeof body.token === "string"
    && /^[A-Za-z0-9_-]{43}$/.test(body.token);
}

function isCommand(body: unknown): body is DeviceCommand {
  return isRecord(body) && typeof body.commandId === "string"
    && typeof body.status === "string" && Object.hasOwn(commandLabels, body.status);
}

const errorMessages: Record<string, string> = {
  DEVICE_CODE_EXISTS: "Mã thiết bị đã tồn tại. Hãy chọn mã khác.",
  DEVICE_NOT_AVAILABLE: "Thiết bị vừa được đăng ký. Hãy tải lại danh sách.",
  DEVICE_REGISTRATION_NOT_PENDING: "Có yêu cầu đã được xử lý. Hãy tải lại danh sách.",
  DEVICE_API_TOKEN_ALREADY_ISSUED: "Thiết bị đã được cấp token. Hãy dùng token đã lưu khi cấp.",
  DEVICE_OFFLINE: "Thiết bị đang ngoại tuyến. Hãy kết nối Simulator rồi thử lại.",
  DEVICE_NOT_APPROVED: "Thiết bị chưa được duyệt.",
  DEVICE_NOT_FOUND: "Không tìm thấy thiết bị.",
  MEDIA_NOT_READY: "Media chưa sẵn sàng để phát. Hãy chọn tệp khác.",
  NETWORK_ERROR: "Không kết nối được AdSync. Hãy thử lại.",
};

export function deviceErrorMessage(error: unknown, fallback: string) {
  return error instanceof ApiRequestError ? errorMessages[error.code] ?? fallback : fallback;
}
