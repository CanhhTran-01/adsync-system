import { ApiRequestError, isRecord, requestApi } from "./request";
import { readServerEvents } from "./sse";

export async function* requestServerEvents(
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

export function parseEventData(context: string, data: string): unknown {
  try { return JSON.parse(data); } catch { throw new ApiRequestError(context, "INVALID_RESPONSE"); }
}

function streamError(context: string, data: string) {
  const body = parseEventData(context, data);
  if (isRecord(body) && typeof body.code === "string" && /^[A-Z_]{1,40}$/.test(body.code)) {
    return new ApiRequestError(context, body.code, typeof body.status === "number" ? body.status : undefined);
  }
  return new ApiRequestError(context, "INVALID_RESPONSE");
}
