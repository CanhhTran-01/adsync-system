import { ApiRequestError, isCount, isPage, isRecord, requestApi } from "../../api/request";
import type { ApiPage } from "../../api/request";
import { mediaTypes } from "../media/api";
import type { MediaType } from "../media/api";

export interface Playlist {
  playlistId: string;
  name: string;
  description: string | null;
  createdBy: string;
  createdAt: string;
  updatedAt: string;
}

export interface PlaylistItem {
  itemId: string;
  mediaId: string;
  originalName: string;
  mediaType: MediaType;
  position: number;
  createdAt: string;
}

export interface PlaylistDetail {
  playlist: Playlist;
  items: PlaylistItem[];
}

export type PlaylistChanges = Partial<Pick<Playlist, "name" | "description">>;
export type PlaylistOperation = "list" | "detail" | "create" | "update" | "delete" | "add" | "remove" | "reorder";

const playlistsPath = "/api/v1/playlists";

function playlistPath(playlistId: string) {
  return `${playlistsPath}/${encodeURIComponent(playlistId)}`;
}

export function requestPlaylists(token: string, page: number, signal: AbortSignal) {
  return requestApi("playlist list", `${playlistsPath}?page=${page}&size=20`, token, isPlaylistPage, { signal });
}

export function requestPlaylist(token: string, playlistId: string, signal: AbortSignal) {
  return requestApi("playlist detail", playlistPath(playlistId), token, isPlaylistDetail, { signal });
}

export function createPlaylist(token: string, name: string, description: string | null, signal: AbortSignal) {
  return requestApi("playlist create", playlistsPath, token, isPlaylist, {
    signal, method: "POST", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ name, description }),
  });
}

export function updatePlaylist(token: string, playlistId: string, changes: PlaylistChanges, signal: AbortSignal) {
  return requestApi("playlist update", playlistPath(playlistId), token, isPlaylist, {
    signal, method: "PATCH", headers: { "Content-Type": "application/json" },
    body: JSON.stringify(changes),
  });
}

export function deletePlaylist(token: string, playlistId: string, signal: AbortSignal) {
  return requestApi("playlist delete", playlistPath(playlistId), token,
    (body, status): body is null => status === 204 && body === null, { signal, method: "DELETE" });
}

export function addPlaylistItem(token: string, playlistId: string, mediaId: string, signal: AbortSignal) {
  return requestApi("playlist add", `${playlistPath(playlistId)}/items`, token, isPlaylistItem, {
    signal, method: "POST", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ mediaId }),
  });
}

export function removePlaylistItem(token: string, playlistId: string, itemId: string, signal: AbortSignal) {
  const path = `${playlistPath(playlistId)}/items/${encodeURIComponent(itemId)}`;
  return requestApi("playlist remove", path, token, (body, status): body is null => status === 204 && body === null,
    { signal, method: "DELETE" });
}

export function reorderPlaylist(token: string, playlistId: string, itemIds: string[], signal: AbortSignal) {
  return requestApi("playlist reorder", `${playlistPath(playlistId)}/items/reorder`, token, isPlaylistDetail, {
    signal, method: "PATCH", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ itemIds }),
  });
}

function isPlaylist(value: unknown): value is Playlist {
  return isRecord(value) && typeof value.playlistId === "string" && typeof value.name === "string"
    && (value.description === null || typeof value.description === "string")
    && typeof value.createdBy === "string"
    && typeof value.createdAt === "string" && typeof value.updatedAt === "string";
}

function isPlaylistItem(value: unknown): value is PlaylistItem {
  return isRecord(value) && typeof value.itemId === "string" && typeof value.mediaId === "string"
    && typeof value.originalName === "string" && typeof value.mediaType === "string"
    && Object.hasOwn(mediaTypes, value.mediaType)
    && isCount(value.position) && value.position > 0 && typeof value.createdAt === "string";
}

function isPlaylistDetail(value: unknown): value is PlaylistDetail {
  return isRecord(value) && isPlaylist(value.playlist)
    && Array.isArray(value.items) && value.items.every(isPlaylistItem);
}

function isPlaylistPage(value: unknown): value is ApiPage<Playlist> {
  return isPage(value, isPlaylist);
}

const operationErrors: Record<PlaylistOperation, string> = {
  list: "Không thể tải danh sách playlist.",
  detail: "Không thể tải chi tiết playlist.",
  create: "Không thể tạo playlist.",
  update: "Không thể lưu playlist.",
  delete: "Không thể xóa playlist.",
  add: "Không thể thêm tệp vào playlist.",
  remove: "Không thể gỡ mục khỏi playlist.",
  reorder: "Không thể lưu thứ tự.",
};

export function playlistErrorMessage(error: unknown, operation: PlaylistOperation) {
  if (error instanceof ApiRequestError) {
    switch (error.code) {
      case "NETWORK_ERROR": return "Không thể kết nối với máy chủ. Kiểm tra kết nối rồi thử lại.";
      case "PLAYLIST_NOT_FOUND": return "Playlist này không còn tồn tại.";
      case "PLAYLIST_IN_USE": return "Playlist đang được chiến dịch hoặc lịch phát sử dụng.";
      case "PLAYLIST_ITEM_NOT_FOUND": return "Mục này đã được gỡ. Hãy tải lại playlist.";
      case "MEDIA_NOT_FOUND": return "Tệp này không còn trong thư viện. Hãy chọn tệp khác.";
      case "MEDIA_NOT_READY": return "Tệp chưa sẵn sàng. Hãy chọn tệp khác.";
      case "INVALID_PLAYLIST_ORDER": return "Danh sách mục đã thay đổi. Hãy tải lại playlist rồi sắp xếp lại.";
    }
    if (error.status === 403) return "Tài khoản của bạn không có quyền thực hiện thao tác này.";
  }
  return `${operationErrors[operation]} Vui lòng thử lại.`;
}
