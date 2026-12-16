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

const context = "AI scheduling preview";

export async function requestSchedulingPreview(
  token: string, text: string, signal: AbortSignal, onUpdate: (update: PreviewUpdate) => void,
) {
  const response = await requestApi(context, "/api/v1/ai/scheduling/preview", token,
    (body): body is Response & { body: ReadableStream<Uint8Array> } => body instanceof Response && body.body !== null
      && Boolean(body.headers.get("Content-Type")?.startsWith("text/event-stream")), {
      method: "POST",
      headers: { "Content-Type": "application/json", Accept: "text/event-stream, application/json" },
      body: JSON.stringify({ text, timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone }),
      signal,
    }, (received) => received.ok ? Promise.resolve(received) : received.json());

  let preview: SchedulingPreview | undefined;
  try {
    for await (const event of readServerEvents(response.body)) {
      signal.throwIfAborted();
      if (event.name === "done") {
        if (!preview) throw new ApiRequestError(context, "INVALID_RESPONSE");
        return preview;
      }
      const update = parseEvent(event.name, event.data);
      if (update?.type === "preview") preview = update.preview;
      if (update) onUpdate(update);
    }
  } catch (error) {
    if (signal.aborted || error instanceof ApiRequestError) throw error;
    throw new ApiRequestError(context, "AI_STREAM_INTERRUPTED");
  }
  throw new ApiRequestError(context, "AI_STREAM_INTERRUPTED");
}

function parseEvent(name: string, data: string): PreviewUpdate | undefined {
  if (name !== "step" && name !== "token" && name !== "preview" && name !== "error") return;
  let body: unknown;
  try { body = JSON.parse(data); } catch { throw new ApiRequestError(context, "INVALID_RESPONSE"); }
  if (name === "preview" && isPreview(body)) return { type: "preview", preview: body };
  if (isRecord(body)) {
    const { step, status, text, code } = body;
    if (name === "error" && typeof code === "string" && /^[A-Z_]{1,40}$/.test(code)) {
      throw new ApiRequestError(context, code, typeof status === "number" ? status : undefined);
    }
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
