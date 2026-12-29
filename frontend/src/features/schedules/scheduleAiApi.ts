import { vietnamTimeZone } from "../../vietnamTime.ts";
import { ApiRequestError, isCount, isRecord, requestApi } from "../../api/request";
import { parseEventData, requestServerEvents } from "../../api/requestServerEvents";
import { isUnassigned } from "./api";
import type { OptimizeRequest, UnassignedPlayback } from "./api";

export type PreviewStep = "campaigns" | "window";
type Candidate = { campaignId: string; name: string; startAt: string; endAt: string };
export type CampaignMatch = {
  requestedName: string;
  status: "MATCHED" | "NOT_FOUND" | "AMBIGUOUS";
  candidates: Candidate[];
};
export type SchedulingPreview = {
  campaigns: CampaignMatch[];
  startAt: string | null;
  endAt: string | null;
  needsClarification: boolean;
};
export type PreviewUpdate =
  | { type: "step"; step: PreviewStep; status: "started" | "completed" }
  | { type: "token"; step: PreviewStep; text: string }
  | { type: "preview"; preview: SchedulingPreview };

export type SchedulingDraft = {
  scheduleVersionId: string;
  versionNumber: number;
  scheduledEntries: number;
  solverScore: string | null;
  unassigned: UnassignedPlayback[];
  confirmation: OptimizeRequest;
};
export type SchedulingDraftUpdate =
  | { type: "step"; status: "started" | "completed" }
  | { type: "draft"; draft: SchedulingDraft }
  | { type: "token"; text: string }
  | { type: "saving" };
export type SchedulingEntry = { id: string; window: { from: string; to: string } };
export type SavedScheduling = SchedulingEntry & {
  request: string;
  preview: SchedulingPreview;
  campaignCommentary: string;
  windowCommentary: string;
  draft: SchedulingDraft | null;
  draftCommentary: string | null;
};
type HistoryPage = { items: SchedulingEntry[]; hasNext: boolean };
const basePath = "/api/v1/ai/scheduling";
const sessionsPath = `${basePath}/sessions`;

export async function requestSchedulingPreview(
  token: string, text: string, signal: AbortSignal, onUpdate: (update: PreviewUpdate) => void,
) {
  const context = "AI scheduling preview";
  const events = requestServerEvents(context, `${basePath}/preview`, token, signal, {
    text, timeZone: vietnamTimeZone,
  });
  let preview: SchedulingPreview | undefined;
  for await (const { name, data } of events) {
    if (name === "done") {
      const body = parseEventData(context, data);
      if (preview && isRecord(body) && typeof body.id === "string") return { id: body.id, preview };
      throw new ApiRequestError(context, "INVALID_RESPONSE");
    }
    const update = parsePreviewEvent(context, name, data);
    if (update?.type === "preview") preview = update.preview;
    if (update) onUpdate(update);
  }
  throw new ApiRequestError(context, "AI_STREAM_INTERRUPTED");
}

export async function requestSchedulingDraft(
  token: string, id: string, confirmation: OptimizeRequest | undefined, signal: AbortSignal,
  onUpdate: (update: SchedulingDraftUpdate) => void,
) {
  const context = "AI scheduling draft";
  const path = `${sessionPath(id)}/draft`;
  for await (const { name, data } of requestServerEvents(context, path, token, signal, confirmation)) {
    const body = parseEventData(context, data);
    if (name === "done" && isRecord(body) && body.id === id && typeof body.explanation === "string") {
      return body.explanation;
    }
    if (name === "draft" && isDraft(body)) onUpdate({ type: name, draft: body });
    else if (name === "saving" && isRecord(body)) onUpdate({ type: name });
    else if (isRecord(body) && body.step === "draft" && name === "step"
      && (body.status === "started" || body.status === "completed")) onUpdate({ type: name, status: body.status });
    else if (isRecord(body) && body.step === "draft" && name === "token" && typeof body.text === "string") {
      onUpdate({ type: name, text: body.text });
    } else throw new ApiRequestError(context, "INVALID_RESPONSE");
  }
  throw new ApiRequestError(context, "AI_STREAM_INTERRUPTED");
}

export function requestSchedulingHistory(token: string, page: number, signal: AbortSignal) {
  return requestApi("AI scheduling history", `${sessionsPath}?page=${page}`, token,
    (value): value is HistoryPage => isRecord(value) && Array.isArray(value.items)
      && value.items.every(isEntry) && typeof value.hasNext === "boolean", { signal });
}

export function requestSavedScheduling(token: string, id: string, signal: AbortSignal) {
  return requestApi("AI scheduling session", sessionPath(id), token, isSaved, { signal });
}

export function deleteSavedScheduling(token: string, id: string, signal: AbortSignal) {
  return requestApi("AI scheduling delete", sessionPath(id), token,
    (value, status): value is null => value === null && status === 204, { method: "DELETE", signal });
}

function sessionPath(id: string) { return `${sessionsPath}/${encodeURIComponent(id)}`; }

function isEntry(value: unknown): value is SchedulingEntry {
  return isRecord(value) && typeof value.id === "string" && isRecord(value.window)
    && isDate(value.window.from) && isDate(value.window.to);
}

function isSaved(value: unknown): value is SavedScheduling {
  return isRecord(value) && typeof value.request === "string" && isPreview(value.preview)
    && typeof value.campaignCommentary === "string" && typeof value.windowCommentary === "string"
    && (value.draft === null || isDraft(value.draft))
    && (value.draftCommentary === null || typeof value.draftCommentary === "string") && isEntry(value);
}

function isDraft(value: unknown): value is SchedulingDraft {
  if (!isRecord(value) || !isRecord(value.confirmation)) return false;
  const { campaignIds, startAt, endAt } = value.confirmation;
  return typeof value.scheduleVersionId === "string" && isCount(value.versionNumber) && isCount(value.scheduledEntries)
    && (value.solverScore === null || typeof value.solverScore === "string")
    && Array.isArray(value.unassigned) && value.unassigned.every(isUnassigned)
    && Array.isArray(campaignIds) && campaignIds.every((id) => typeof id === "string") && isDate(startAt) && isDate(endAt);
}

function parsePreviewEvent(context: string, name: string, data: string): PreviewUpdate | undefined {
  if (name !== "step" && name !== "token" && name !== "preview") return;
  const body = parseEventData(context, data);
  if (name === "preview" && isPreview(body)) return { type: "preview", preview: body };
  if (isRecord(body)) {
    const { step, status, text } = body;
    if (step === "campaigns" || step === "window") {
      if (name === "step" && (status === "started" || status === "completed")) return { type: name, step, status };
      if (name === "token" && typeof text === "string") return { type: name, step, text };
    }
  }
  throw new ApiRequestError(context, "INVALID_RESPONSE");
}

function isPreview(body: unknown): body is SchedulingPreview {
  return isRecord(body) && Array.isArray(body.campaigns) && body.campaigns.every(isCampaignMatch)
    && (body.startAt === null || isDate(body.startAt)) && (body.endAt === null || isDate(body.endAt))
    && typeof body.needsClarification === "boolean";
}

function isCampaignMatch(body: unknown): body is CampaignMatch {
  return isRecord(body) && typeof body.requestedName === "string"
    && (body.status === "MATCHED" || body.status === "NOT_FOUND" || body.status === "AMBIGUOUS")
    && Array.isArray(body.candidates) && body.candidates.every((candidate: unknown) => isRecord(candidate)
      && typeof candidate.campaignId === "string" && typeof candidate.name === "string"
      && isDate(candidate.startAt) && isDate(candidate.endAt));
}

function isDate(value: unknown): value is string {
  return typeof value === "string" && Number.isFinite(Date.parse(value));
}
