const uuidPattern = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/;

export function isUuid(value) {
  return typeof value === "string" && uuidPattern.test(value);
}

export class PlaybackError extends Error {
  constructor(code, message) {
    super(message);
    this.code = code;
  }
}

export function validMedia(media) {
  if (!media || !["VIDEO", "IMAGE", "AUDIO"].includes(media.mediaType)
      || !isUuid(media.mediaId) || typeof media.downloadUrl !== "string"
      || typeof media.checksumSha256 !== "string" || !/^[0-9a-f]{64}$/i.test(media.checksumSha256)) return false;
  try {
    const url = new URL(media.downloadUrl);
    return ["http:", "https:"].includes(url.protocol) && !url.username && !url.password;
  } catch {
    return false;
  }
}

export async function fetchMedia(url, signal, cache = "default") {
  try {
    const response = await fetch(url, { credentials: "omit", cache, signal });
    if (!response.ok || !response.body) throw new Error();
    return response;
  } catch (error) {
    signal.throwIfAborted();
    throw downloadError(error);
  }
}

export function downloadError(cause) {
  const error = new PlaybackError("DOWNLOAD_FAILED", "Không tải được media từ MinIO. Kiểm tra địa chỉ tải và CORS.");
  error.cause = cause;
  return error;
}

export async function verifyChecksum(blob, expected) {
  const hash = await crypto.subtle.digest("SHA-256", await blob.arrayBuffer());
  const actual = Array.from(new Uint8Array(hash), byte => byte.toString(16).padStart(2, "0")).join("");
  if (actual !== expected.toLowerCase()) {
    throw new PlaybackError("CHECKSUM_MISMATCH", "SHA-256 của tệp tải về không khớp.");
  }
}
