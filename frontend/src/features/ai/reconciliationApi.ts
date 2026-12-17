import { ApiRequestError, isCount, isRecord, requestApi } from "../../api/request";
import { parseEventData, requestServerEvents } from "../../api/requestServerEvents";
import type { ReportPeriod } from "../reports/reportPeriods";

export const reconciliationSteps = ["TARGET", "PLANNED", "COMPLETED", "DIFFERENCES"] as const;
export type ReconciliationStep = typeof reconciliationSteps[number];
export type ReconciliationInput = ReportPeriod & { campaignId: string; note: string };
export type Target = { campaignId: string; name: string; playTarget: string | null; startAt: string; endAt: string };
export type Planned = { planned: number; devicesWithPlays: number; targetDevicesWithoutFullEvidence: number };
export type Actual = { completed: number; completedTowardTarget: number; remaining: string | null; countedThrough: string };
export type DeviceDifference = { deviceId: string; name: string; planned: number; completed: number;
  difference: number; scheduleEvidenceFrom: string | null };
export type ReconciliationFacts = { target: Target; planned: Planned; actual: Actual; devices: DeviceDifference[] };
export type ReconciliationEntry = { id: string; campaignName: string; window: ReportPeriod };
type HistoryPage = { items: ReconciliationEntry[]; hasNext: boolean };
export type SavedReconciliation = { id: string; window: ReportPeriod; report: {
  facts: ReconciliationFacts; explanations: Record<ReconciliationStep, string>; note: string;
} };
export type ReconciliationUpdate =
  | { type: "period"; window: ReportPeriod }
  | { type: "step"; step: ReconciliationStep; status: "started" | "completed" }
  | { type: "metrics"; facts: Partial<ReconciliationFacts> }
  | { type: "token"; step: ReconciliationStep; text: string }
  | { type: "saving" };

const basePath = "/api/v1/ai/reconciliation";

export async function runReconciliation(token: string, { campaignId, ...input }: ReconciliationInput,
  signal: AbortSignal, onUpdate: (update: ReconciliationUpdate) => void) {
  const context = "AI campaign reconciliation";
  const path = `${basePath}/campaigns/${encodeURIComponent(campaignId)}`;
  for await (const { name, data } of requestServerEvents(context, path, token, signal, input)) {
    const body = parseEventData(context, data);
    if (name === "done" && isRecord(body) && typeof body.id === "string") return body.id;
    const update = toUpdate(name, body);
    if (!update) throw new ApiRequestError(context, "INVALID_RESPONSE");
    onUpdate(update);
  }
  throw new ApiRequestError(context, "AI_STREAM_INTERRUPTED");
}

export function requestReconciliationHistory(token: string, page: number, signal: AbortSignal) {
  return requestApi("AI reconciliation history", `${basePath}/sessions?page=${page}`, token,
    (body): body is HistoryPage => isRecord(body) && Array.isArray(body.items) && body.items.every(isEntry)
      && typeof body.hasNext === "boolean", { signal });
}

export function requestSavedReconciliation(token: string, id: string, signal: AbortSignal) {
  return requestApi("AI reconciliation session", sessionPath(id), token, isSaved, { signal });
}

export function deleteReconciliation(token: string, id: string, signal: AbortSignal) {
  return requestApi("AI reconciliation delete", sessionPath(id), token,
    (body, status): body is null => body === null && status === 204, { method: "DELETE", signal });
}

function sessionPath(id: string) { return `${basePath}/sessions/${encodeURIComponent(id)}`; }

function toUpdate(name: string, body: unknown): ReconciliationUpdate | undefined {
  if (name === "period" && isWindow(body)) return { type: name, window: body };
  if (name === "saving" && isRecord(body)) return { type: name };
  if (!isRecord(body) || !isStep(body.step)) return;
  const { step, status, text, counts } = body;
  if (name === "step" && (status === "started" || status === "completed")) return { type: name, step, status };
  if (name === "token" && typeof text === "string") return { type: name, step, text };
  if (name === "metrics") {
    if (step === "TARGET" && isTarget(counts)) return { type: name, facts: { target: counts } };
    if (step === "PLANNED" && isPlanned(counts)) return { type: name, facts: { planned: counts } };
    if (step === "COMPLETED" && isActual(counts)) return { type: name, facts: { actual: counts } };
    if (step === "DIFFERENCES" && isDevices(counts)) return { type: name, facts: { devices: counts } };
  }
}

function isStep(value: unknown): value is ReconciliationStep {
  return reconciliationSteps.some((step) => step === value);
}

function isTime(value: unknown): value is string {
  return typeof value === "string" && Number.isFinite(Date.parse(value));
}

function isWindow(value: unknown): value is ReportPeriod {
  return isRecord(value) && isTime(value.from) && isTime(value.to) && Date.parse(value.from) <= Date.parse(value.to);
}

function isEntry(value: unknown): value is ReconciliationEntry {
  return isRecord(value) && typeof value.id === "string" && typeof value.campaignName === "string" && isWindow(value.window);
}

function isSaved(value: unknown): value is SavedReconciliation {
  if (!isRecord(value) || typeof value.id !== "string" || !isWindow(value.window) || !isRecord(value.report)) return false;
  const { explanations, facts, note } = value.report;
  return typeof note === "string" && isRecord(explanations) && isRecord(facts) && isTarget(facts.target)
    && isPlanned(facts.planned) && isActual(facts.actual) && isDevices(facts.devices)
    && reconciliationSteps.every((step) => typeof explanations[step] === "string");
}

function isDecimal(value: unknown) { return value === null || (typeof value === "string" && /^\d+$/.test(value)); }

function isTarget(value: unknown): value is Target {
  return isRecord(value) && typeof value.campaignId === "string" && typeof value.name === "string"
    && isDecimal(value.playTarget) && isTime(value.startAt) && isTime(value.endAt);
}

function isPlanned(value: unknown): value is Planned {
  return isRecord(value) && isCount(value.planned) && isCount(value.devicesWithPlays)
    && isCount(value.targetDevicesWithoutFullEvidence);
}

function isActual(value: unknown): value is Actual {
  return isRecord(value) && isCount(value.completed) && isCount(value.completedTowardTarget)
    && isDecimal(value.remaining) && isTime(value.countedThrough);
}

function isDevices(value: unknown): value is DeviceDifference[] {
  return Array.isArray(value) && value.every((row: unknown) => isRecord(row) && typeof row.deviceId === "string"
    && typeof row.name === "string" && isCount(row.planned) && isCount(row.completed) && Number.isSafeInteger(row.difference)
    && (row.scheduleEvidenceFrom === null || isTime(row.scheduleEvidenceFrom)));
}

export function reconciliationError(error: unknown, fallback: string) {
  if (!(error instanceof ApiRequestError)) return fallback;
  switch (error.code) {
    case "CAMPAIGN_NOT_FOUND": return "Chiến dịch không còn khả dụng. Hãy chọn lại chiến dịch.";
    case "VALIDATION_ERROR": return "Kỳ báo cáo không hợp lệ. Hãy kiểm tra lại thời gian.";
    case "AI_RECONCILIATION_SESSION_NOT_FOUND": return "Phiên này không còn trong lịch sử.";
    case "AI_PROVIDER_UNAVAILABLE": return "Không kết nối được với dịch vụ AI. Hãy thử lại.";
    case "AI_INVALID_RESPONSE": return "AI chưa trả lời phần này. Hãy thử chạy lại.";
    case "AI_STREAM_INTERRUPTED": return "Kết nối bị ngắt khi đang nhận báo cáo. Hãy thử chạy lại.";
    default: return fallback;
  }
}
