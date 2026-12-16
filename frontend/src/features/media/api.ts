import { ApiRequestError, isCount, isPage, isRecord, requestApi } from "../../api/request";
import type { ApiPage } from "../../api/request";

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
  createdBy: string;
  createdByName?: string | null;
  createdAt: string;
}

type MediaPage = ApiPage<MediaAsset>;

export interface MediaQuery {
  keyword: string;
  mediaType: MediaType | "";
  processingStatus: MediaStatus | "";
  page: number;
}

type Operation = "list" | "detail" | "upload";

const mediaPath = "/api/v1/media";

export function requestMediaPage(accessToken: string, query: MediaQuery, signal: AbortSignal) {
  const params = new URLSearchParams({ page: String(query.page), size: "20" });
  if (query.keyword.trim()) params.set("keyword", query.keyword.trim());
  if (query.mediaType) params.set("mediaType", query.mediaType);
  if (query.processingStatus) params.set("processingStatus", query.processingStatus);
  return requestApi("media list", `${mediaPath}?${params}`, accessToken, isMediaPage, { signal });
}

export function requestMediaDetail(accessToken: string, mediaId: string, signal: AbortSignal) {
  return requestApi("media detail", `${mediaPath}/${encodeURIComponent(mediaId)}`, accessToken, isMediaAsset, { signal });
}

export function requestUpload(accessToken: string, file: File, signal: AbortSignal) {
  const body = new FormData();
  body.append("file", file);
  return requestApi("media upload", mediaPath, accessToken, isMediaAsset, { method: "POST", body, signal });
}

function isPositiveOrNull(value: unknown) {
  return value === null || (isCount(value) && value > 0);
}

function isMediaPage(value: unknown): value is MediaPage {
  return isPage(value, isMediaAsset);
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
    && typeof value.createdBy === "string"
    && (value.createdByName == null || typeof value.createdByName === "string")
    && Number.isFinite(Date.parse(value.createdAt));
}

export function mediaErrorMessage(error: unknown, operation: Operation) {
  if (error instanceof ApiRequestError) {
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
