import { requestApi } from "../../api/request";

export interface LoginCredentials {
  email: string;
  password: string;
}

export type LoginField = keyof LoginCredentials;

export interface UserProfile {
  id: string;
  email: string;
  displayName: string | null;
  role: "ADMIN" | "USER";
}

export type NewUser = LoginCredentials & { displayName: string };

export function requestCreateUser(accessToken: string, values: NewUser, signal: AbortSignal) {
  return requestApi("create user", "/api/v1/users", accessToken,
    (body): body is UserProfile => isUserProfile(body) && body.role === "USER",
    { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(values), signal });
}

interface LoginResponse {
  accessToken: string;
  tokenType: "Bearer";
  expiresIn: number;
}

type IdentityOperation = "login" | "profile";

export class IdentityRequestError extends Error {
  constructor(
    readonly operation: IdentityOperation,
    readonly code: string,
    readonly status?: number,
    readonly fields: LoginField[] = [],
  ) {
    super(code);
    console.error("[AdSync identity]", { operation, code, status });
  }
}

export function requestLogin(credentials: LoginCredentials): Promise<LoginResponse> {
  return requestIdentity("login", "/api/v1/auth/login", isLoginResponse, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(credentials),
  });
}

export function requestProfile(accessToken: string, signal?: AbortSignal): Promise<UserProfile> {
  return requestIdentity("profile", "/api/v1/users/me", isUserProfile, {
    headers: { Authorization: `Bearer ${accessToken}` },
    signal,
  });
}

async function requestIdentity<T>(
  operation: IdentityOperation,
  path: string,
  isExpectedResponse: (body: unknown) => body is T,
  options: RequestInit,
): Promise<T> {
  let response: Response;
  try {
    response = await fetch(path, options);
  } catch (error) {
    if (options.signal?.aborted) throw error;
    throw new IdentityRequestError(operation, "NETWORK_ERROR");
  }

  const body: unknown = await response.json().catch(() => null);
  options.signal?.throwIfAborted();

  // Chỉ đọc mã lỗi và tên trường, tránh ghi nội dung phản hồi có thể chứa dữ liệu riêng tư.
  if (!response.ok) {
    const error = isObject(body) ? body : {};
    const code = typeof error.code === "string" && /^[A-Z_]{1,40}$/.test(error.code)
      ? error.code
      : "HTTP_ERROR";
    const fields = getInvalidFields(error.details);
    throw new IdentityRequestError(operation, code, response.status, fields);
  }
  if (!isExpectedResponse(body)) {
    throw new IdentityRequestError(operation, "INVALID_RESPONSE", response.status);
  }
  return body;
}

function getInvalidFields(details: unknown): LoginField[] {
  if (!Array.isArray(details)) return [];
  return details.flatMap((detail: unknown) => {
    if (isObject(detail) && (detail.field === "email" || detail.field === "password")) {
      return [detail.field];
    }
    return [];
  });
}

function isObject(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

function isLoginResponse(body: unknown): body is LoginResponse {
  return isObject(body) && typeof body.accessToken === "string" && body.accessToken.length > 0
    && body.tokenType === "Bearer" && typeof body.expiresIn === "number"
    && Number.isFinite(body.expiresIn) && body.expiresIn > 0;
}

function isUserProfile(body: unknown): body is UserProfile {
  return isObject(body) && typeof body.id === "string" && typeof body.email === "string"
    && (body.displayName === null || typeof body.displayName === "string")
    && (body.role === "ADMIN" || body.role === "USER");
}
