import { ApiRequestError, isCount, isRecord, requestApi } from "../../api/request";
import { parseEventData, requestServerEvents } from "../../api/requestServerEvents";

export const summarySteps = ["DEVICES", "ACKNOWLEDGEMENTS", "PLAYBACK", "SUMMARY"] as const;
export type SummaryStep = typeof summarySteps[number];
type DeviceCounts = { total: number; online: number; offline: number };
type AckCounts = { total: number; acknowledged: number; awaitingAck: number; failed: number; expired: number };
type PlaybackCounts = { recorded: number; completed: number; reportingDevices: number };
export type Facts = { devices: DeviceCounts; acknowledgements: AckCounts; playback: PlaybackCounts };
type DeviceStatus = { id: string; name: string; code: string; online: boolean; lastSeenAt: string | null };
type ScheduleAck = { id: string; device: string; status: string; createdAt: string; acknowledgedAt: string | null };
type PlaybackActivity = { id: string; device: string; startedAt: string; endedAt: string; result: string };
export type Details = { devices: DeviceStatus[]; acknowledgements: ScheduleAck[]; playback: PlaybackActivity[] };
export type SummaryWindow = { from: string; to: string };
export type SummaryEntry = { id: string; window: SummaryWindow };
type HistoryPage = { items: SummaryEntry[]; hasNext: boolean };
export type SavedSummary = SummaryEntry & {
  report: { note: string; facts: Facts; explanations: Record<SummaryStep, string>; details?: Details | null };
};
export type SummaryUpdate =
  | { type: "period"; window: SummaryWindow }
  | { type: "step"; step: SummaryStep; status: "started" | "completed" }
  | { type: "metrics"; facts: Partial<Facts>; details?: Partial<Details> }
  | { type: "token"; step: SummaryStep; text: string }
  | { type: "saving" };

const basePath = "/api/v1/ai/operations";

export async function requestOperationsSummary(
  token: string, note: string, signal: AbortSignal, onUpdate: (update: SummaryUpdate) => void,
) {
  const context = "AI operations summary";
  for await (const { name, data } of requestServerEvents(context, `${basePath}/summary`, token, signal, { note })) {
    const body = parseEventData(context, data);
    if (name === "done" && isRecord(body) && typeof body.id === "string") return body.id;
    const update = toUpdate(name, body);
    if (!update) throw new ApiRequestError(context, "INVALID_RESPONSE");
    onUpdate(update);
  }
  throw new ApiRequestError(context, "AI_STREAM_INTERRUPTED");
}

export function requestSummaryHistory(token: string, page: number, signal: AbortSignal) {
  return requestApi("AI operations history", `${basePath}/sessions?page=${page}`, token,
    (value): value is HistoryPage => isRecord(value) && Array.isArray(value.items)
      && value.items.every(isEntry) && typeof value.hasNext === "boolean", { signal });
}

export function requestSavedSummary(token: string, id: string, signal: AbortSignal) {
  return requestApi("AI operations session", sessionPath(id), token, isSavedSummary, { signal });
}

export function deleteSavedSummary(token: string, id: string, signal: AbortSignal) {
  return requestApi("AI operations delete", sessionPath(id), token,
    (value, status): value is null => value === null && status === 204, { method: "DELETE", signal });
}

function sessionPath(id: string) { return `${basePath}/sessions/${encodeURIComponent(id)}`; }

function toUpdate(name: string, body: unknown): SummaryUpdate | undefined {
  if (name === "period" && isWindow(body)) return { type: name, window: body };
  if (name === "saving" && isRecord(body)) return { type: name };
  if (!isRecord(body) || !isStep(body.step)) return;
  const { step, status, text, counts, details } = body;
  if (name === "step" && (status === "started" || status === "completed")) return { type: name, step, status };
  if (name === "token" && typeof text === "string") return { type: name, step, text };
  if (name === "metrics") {
    if (step === "DEVICES" && isDeviceCounts(counts) && (details == null || isDeviceRows(details))) {
      return { type: name, facts: { devices: counts }, details: details ? { devices: details } : undefined };
    }
    if (step === "ACKNOWLEDGEMENTS" && isAckCounts(counts) && (details == null || isAckRows(details))) {
      return { type: name, facts: { acknowledgements: counts }, details: details ? { acknowledgements: details } : undefined };
    }
    if (step === "PLAYBACK" && isPlaybackCounts(counts) && (details == null || isPlaybackRows(details))) {
      return { type: name, facts: { playback: counts }, details: details ? { playback: details } : undefined };
    }
  }
}

function isStep(value: unknown): value is SummaryStep {
  return summarySteps.some((step) => step === value);
}

function isWindow(value: unknown): value is SummaryWindow {
  return isRecord(value) && typeof value.from === "string" && typeof value.to === "string"
    && Date.parse(value.from) < Date.parse(value.to);
}

function isEntry(value: unknown): value is SummaryEntry {
  return isRecord(value) && typeof value.id === "string" && isWindow(value.window);
}

function isSavedSummary(value: unknown): value is SavedSummary {
  if (!isRecord(value) || !isRecord(value.report)) return false;
  const { note, facts, explanations, details } = value.report;
  return isEntry(value) && typeof note === "string" && isRecord(facts) && isRecord(explanations)
    && isDeviceCounts(facts.devices) && isAckCounts(facts.acknowledgements) && isPlaybackCounts(facts.playback)
    && summarySteps.every((step) => typeof explanations[step] === "string")
    && (details == null || (isRecord(details) && isDeviceRows(details.devices)
      && isAckRows(details.acknowledgements) && isPlaybackRows(details.playback)));
}

function isTimestamp(value: unknown): value is string {
  return typeof value === "string" && Number.isFinite(Date.parse(value));
}

function isDeviceRows(value: unknown): value is DeviceStatus[] {
  return Array.isArray(value) && value.every((entry: unknown) => isRecord(entry) && typeof entry.id === "string"
    && typeof entry.name === "string" && typeof entry.code === "string" && typeof entry.online === "boolean"
    && (entry.lastSeenAt === null || isTimestamp(entry.lastSeenAt)));
}

function isAckRows(value: unknown): value is ScheduleAck[] {
  return Array.isArray(value) && value.every((entry: unknown) => isRecord(entry) && typeof entry.id === "string"
    && typeof entry.device === "string" && typeof entry.status === "string" && isTimestamp(entry.createdAt)
    && (entry.acknowledgedAt === null || isTimestamp(entry.acknowledgedAt)));
}

function isPlaybackRows(value: unknown): value is PlaybackActivity[] {
  return Array.isArray(value) && value.every((entry: unknown) => isRecord(entry) && typeof entry.id === "string"
    && typeof entry.device === "string" && typeof entry.result === "string" && isTimestamp(entry.startedAt)
    && isTimestamp(entry.endedAt));
}

function isDeviceCounts(value: unknown): value is DeviceCounts {
  return hasCounts(value, ["total", "online", "offline"]);
}

function isAckCounts(value: unknown): value is AckCounts {
  return hasCounts(value, ["total", "acknowledged", "awaitingAck", "failed", "expired"]);
}

function isPlaybackCounts(value: unknown): value is PlaybackCounts {
  return hasCounts(value, ["recorded", "completed", "reportingDevices"]);
}

function hasCounts(value: unknown, fields: string[]) {
  return isRecord(value) && fields.every((field) => isCount(value[field]));
}

export function summaryError(error: unknown, fallback: string) {
  if (!(error instanceof ApiRequestError)) return fallback;
  switch (error.code) {
    case "AI_PROVIDER_UNAVAILABLE": return "Không kết nối được với dịch vụ AI. Hãy thử lại.";
    case "AI_INVALID_RESPONSE": return "AI chưa trả lời phần này. Hãy thử chạy lại.";
    case "AI_OPERATIONS_SESSION_NOT_FOUND": return "Phiên này không còn trong lịch sử.";
    case "AI_STREAM_INTERRUPTED": return "Kết nối bị ngắt khi đang nhận báo cáo. Hãy thử chạy lại.";
    default: return fallback;
  }
}
