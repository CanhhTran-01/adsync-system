export const mediaTypes = { IMAGE: "Ảnh", VIDEO: "Video", AUDIO: "Âm thanh" } as const;

export const mediaStatuses = {
  UPLOADING: "Đang tải lên",
  PROCESSING: "Đang xử lý",
  READY: "Sẵn sàng",
  FAILED: "Thất bại",
} as const;

export type MediaType = keyof typeof mediaTypes;
export type MediaStatus = keyof typeof mediaStatuses;

export interface MediaAsset {
  mediaId: string;
  originalName: string;
  mediaType: MediaType;
  mimeType: string;
  fileExtension: string;
  fileSize: number;
  checksum: string;
  processingStatus: MediaStatus;
  durationSeconds: number | null;
  width: number | null;
  height: number | null;
  hasThumbnail: boolean;
  createdAt: string;
}

export interface MediaPage {
  items: MediaAsset[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface MediaQuery {
  keyword: string;
  mediaType: MediaType | "";
  processingStatus: MediaStatus | "";
  page: number;
}

type Operation = "list" | "detail" | "upload";

export class MediaRequestError extends Error {
  constructor(readonly operation: Operation, readonly code: string, readonly status?: number) {
    super(code);
    console.error("[AdSync media]", { operation, code, status });
  }
}

const mediaPath = "/api/v1/media";

export function requestMediaPage(accessToken: string, query: MediaQuery, signal: AbortSignal) {
  const params = new URLSearchParams({ page: String(query.page), size: "20" });
  if (query.keyword.trim()) params.set("keyword", query.keyword.trim());
  if (query.mediaType) params.set("mediaType", query.mediaType);
  if (query.processingStatus) params.set("processingStatus", query.processingStatus);
  return requestMedia("list", `${mediaPath}?${params}`, accessToken, signal, isMediaPage);
}

export function requestMediaDetail(accessToken: string, mediaId: string, signal: AbortSignal) {
  return requestMedia("detail", `${mediaPath}/${encodeURIComponent(mediaId)}`, accessToken, signal, isMediaAsset);
}

export function requestUpload(accessToken: string, file: File, signal: AbortSignal) {
  const body = new FormData();
  body.append("file", file);
  return requestMedia("upload", mediaPath, accessToken, signal, isMediaAsset, { method: "POST", body });
}

async function requestMedia<T>(
  operation: Operation,
  path: string,
  accessToken: string,
  signal: AbortSignal,
  validate: (body: unknown) => body is T,
  options?: Pick<RequestInit, "method" | "body">,
): Promise<T> {
  let response: Response;
  try {
    response = await fetch(path, { ...options, headers: { Authorization: `Bearer ${accessToken}` }, signal });
  } catch (error) {
    if (signal.aborted) throw error;
    throw new MediaRequestError(operation, "NETWORK_ERROR");
  }

  const body: unknown = await response.json().catch(() => null);
  signal.throwIfAborted();
  if (!response.ok) {
    const code = isRecord(body) && typeof body.code === "string" && /^[A-Z_]{1,40}$/.test(body.code)
      ? body.code : "HTTP_ERROR";
    throw new MediaRequestError(operation, code, response.status);
  }
  if (!validate(body)) throw new MediaRequestError(operation, "INVALID_RESPONSE", response.status);
  return body;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

function isCount(value: unknown): value is number {
  return typeof value === "number" && Number.isSafeInteger(value) && value >= 0;
}

function isPositiveOrNull(value: unknown) {
  return value === null || (isCount(value) && value > 0);
}

function isMediaPage(value: unknown): value is MediaPage {
  return isRecord(value) && Array.isArray(value.items) && value.items.every(isMediaAsset)
    && isCount(value.page) && isCount(value.size) && value.size > 0
    && isCount(value.totalElements) && isCount(value.totalPages);
}

function isMediaAsset(value: unknown): value is MediaAsset {
  return isRecord(value)
    && typeof value.mediaId === "string" && typeof value.originalName === "string"
    && typeof value.mediaType === "string" && Object.hasOwn(mediaTypes, value.mediaType)
    && typeof value.processingStatus === "string" && Object.hasOwn(mediaStatuses, value.processingStatus)
    && typeof value.mimeType === "string" && typeof value.fileExtension === "string"
    && isCount(value.fileSize) && typeof value.checksum === "string"
    && isPositiveOrNull(value.durationSeconds) && isPositiveOrNull(value.width) && isPositiveOrNull(value.height)
    && typeof value.hasThumbnail === "boolean" && typeof value.createdAt === "string"
    && Number.isFinite(Date.parse(value.createdAt));
}

export function mediaErrorMessage(error: unknown, operation: Operation) {
  if (error instanceof MediaRequestError) {
    switch (error.code) {
      case "NETWORK_ERROR": return "Không thể kết nối với máy chủ. Kiểm tra kết nối rồi thử lại.";
      case "MEDIA_NOT_FOUND": return "Tệp này không còn trong thư viện.";
      case "MEDIA_TOO_LARGE": return "Tệp vượt giới hạn dung lượng của máy chủ. Hãy chọn tệp nhỏ hơn.";
      case "UNSUPPORTED_MEDIA": return "Định dạng không được hỗ trợ hoặc không khớp với đuôi tệp.";
      case "INVALID_MEDIA": return "Tệp rỗng hoặc không đọc được. Hãy chọn tệp khác.";
      case "MEDIA_STORAGE_UNAVAILABLE": return "Kho lưu trữ đang gián đoạn. Vui lòng thử lại sau.";
      case "MEDIA_PROCESSOR_UNAVAILABLE": return "Bộ xử lý media đang gián đoạn. Vui lòng thử lại sau.";
    }
    if (error.status === 403) return "Tài khoản của bạn không có quyền thực hiện thao tác này.";
  }
  if (operation === "upload") return "Không thể tải tệp lên. Vui lòng thử lại.";
  return operation === "list" ? "Không thể tải thư viện media." : "Không thể tải chi tiết tệp.";
}
