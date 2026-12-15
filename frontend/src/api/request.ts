export interface ApiPage<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export class ApiRequestError extends Error {
  constructor(context: string, readonly code: string, readonly status?: number) {
    super(code);
    console.error(`[AdSync ${context}]`, { code, status });
  }
}

export async function requestApi<T>(
  context: string,
  path: string,
  accessToken: string,
  validate: (body: unknown, status: number) => body is T,
  options: RequestInit & { signal: AbortSignal },
  readBody: (response: Response) => Promise<unknown> = (response) => response.json(),
): Promise<T> {
  const headers = new Headers(options.headers);
  headers.set("Authorization", `Bearer ${accessToken}`);

  let response: Response;
  try {
    response = await fetch(path, { ...options, headers });
  } catch (error) {
    if (options.signal.aborted) throw error;
    throw new ApiRequestError(context, "NETWORK_ERROR");
  }

  const body: unknown = response.status === 204 ? null : await readBody(response).catch(() => null);
  options.signal.throwIfAborted();
  if (!response.ok) {
    const code = isRecord(body) && typeof body.code === "string" && /^[A-Z_]{1,40}$/.test(body.code)
      ? body.code : "HTTP_ERROR";
    throw new ApiRequestError(context, code, response.status);
  }
  if (!validate(body, response.status)) throw new ApiRequestError(context, "INVALID_RESPONSE", response.status);
  return body;
}

export function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

export function isCount(value: unknown): value is number {
  return typeof value === "number" && Number.isSafeInteger(value) && value >= 0;
}

export function isPage<T>(value: unknown, isItem: (value: unknown) => value is T): value is ApiPage<T> {
  return isRecord(value) && Array.isArray(value.items) && value.items.every(isItem)
    && isCount(value.page) && isCount(value.size) && value.size > 0
    && isCount(value.totalElements) && isCount(value.totalPages);
}
