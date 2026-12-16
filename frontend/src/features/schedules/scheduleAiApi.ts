import { ApiRequestError, isRecord, requestApi } from "../../api/request";
import { readServerEvents } from "../../api/sse";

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

export async function requestSchedulingPreview(
  token: string, text: string, signal: AbortSignal, onUpdate: (update: PreviewUpdate) => void,
) {
  const context = "AI scheduling preview";
  const events = schedulingEvents(context, "/api/v1/ai/scheduling/preview", token, signal, {
    text, timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone,
  });
  let preview: SchedulingPreview | undefined;
  for await (const { name, data } of events) {
    if (name === "done") break;
    const update = parsePreviewEvent(context, name, data);
    if (update?.type === "preview") preview = update.preview;
    if (update) onUpdate(update);
  }
  if (!preview) throw new ApiRequestError(context, "INVALID_RESPONSE");
  return preview;
}

export async function requestDraftExplanation(
  token: string, draftId: string, signal: AbortSignal, onText: (text: string) => void,
) {
  const context = "AI schedule draft explanation";
  const path = `/api/v1/ai/scheduling/drafts/${encodeURIComponent(draftId)}/explanation`;
  let explanation = "";
  for await (const { name, data } of schedulingEvents(context, path, token, signal)) {
    if (name === "done") break;
    if (name !== "token") continue;
    const body = parseData(context, data);
    if (!isRecord(body) || typeof body.text !== "string") throw new ApiRequestError(context, "INVALID_RESPONSE");
    explanation += body.text;
    onText(explanation);
  }
  if (!explanation.trim()) throw new ApiRequestError(context, "AI_INVALID_RESPONSE");
  return explanation;
}

async function* schedulingEvents(
  context: string, path: string, token: string, signal: AbortSignal, body?: object,
) {
  const headers = new Headers({ Accept: "text/event-stream, application/json" });
  if (body) headers.set("Content-Type", "application/json");
  const response = await requestApi(context, path, token,
    (body): body is Response & { body: ReadableStream<Uint8Array> } => body instanceof Response && body.body !== null
      && Boolean(body.headers.get("Content-Type")?.startsWith("text/event-stream")), {
      method: "POST",
      headers,
      body: body ? JSON.stringify(body) : undefined,
      signal,
    }, (received) => received.ok ? Promise.resolve(received) : received.json());

  try {
    for await (const event of readServerEvents(response.body)) {
      signal.throwIfAborted();
      if (event.name === "error") throw streamError(context, event.data);
      yield event;
      if (event.name === "done") return;
    }
  } catch (error) {
    if (signal.aborted || error instanceof ApiRequestError) throw error;
    throw new ApiRequestError(context, "AI_STREAM_INTERRUPTED");
  }
  throw new ApiRequestError(context, "AI_STREAM_INTERRUPTED");
}

function parsePreviewEvent(context: string, name: string, data: string): PreviewUpdate | undefined {
  if (name !== "step" && name !== "token" && name !== "preview") return;
  const body = parseData(context, data);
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

function streamError(context: string, data: string) {
  const body = parseData(context, data);
  if (isRecord(body) && typeof body.code === "string" && /^[A-Z_]{1,40}$/.test(body.code)) {
    return new ApiRequestError(context, body.code, typeof body.status === "number" ? body.status : undefined);
  }
  return new ApiRequestError(context, "INVALID_RESPONSE");
}

function parseData(context: string, data: string): unknown {
  try { return JSON.parse(data); } catch { throw new ApiRequestError(context, "INVALID_RESPONSE"); }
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
