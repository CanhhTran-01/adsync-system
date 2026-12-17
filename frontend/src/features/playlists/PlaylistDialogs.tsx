import { useCallback, useId, useState } from "react";
import type { FormEvent } from "react";
import { useApiQuery } from "../../api/useApiQuery";
import { Dialog } from "../../components/Dialog";
import { Toast } from "../../components/Toast";
import type { ToastMessage } from "../../components/Toast";
import { mediaErrorMessage, mediaTypes, requestMediaPage } from "../media/api";
import { addPlaylistItem, createPlaylist, deletePlaylist, updatePlaylist } from "./api";
import type { Playlist, PlaylistChanges, PlaylistItem } from "./api";
import { PlaylistPager } from "./PlaylistPager";
import { usePlaylistAction } from "./usePlaylistAction";
import type { PlaylistAccess } from "./usePlaylistAction";

type DialogAccess = Pick<PlaylistAccess, "accessToken" | "onSessionExpired"> & { onDismiss: () => void };

export function PlaylistFormDialog({ playlist, accessToken, onSessionExpired, onDismiss, onSaved }: DialogAccess & {
  playlist?: Playlist;
  onSaved: (playlist: Playlist) => void;
}) {
  const [name, setName] = useState(playlist?.name ?? "");
  const [description, setDescription] = useState(playlist?.description ?? "");
  const [nameError, setNameError] = useState(false);
  const [toast, setToast] = useState<ToastMessage | null>(null);
  const dismissToast = useCallback(() => setToast(null), []);
  const action = usePlaylistAction(onSessionExpired, setToast);
  const nameId = useId();
  const busy = action.busy !== null;
  const fieldError = nameError || action.failure?.code === "VALIDATION_ERROR";

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!name.trim()) {
      setNameError(true);
      setToast({ tone: "error", message: "Hãy nhập tên playlist." });
      event.currentTarget.querySelector("input")?.focus();
      return;
    }
    if (playlist) {
      const changes: PlaylistChanges = {};
      if (name !== playlist.name) changes.name = name.trim();
      if (description !== (playlist.description ?? "")) changes.description = description.trim() || null;
      void action.run("update", (signal) => updatePlaylist(accessToken, playlist.playlistId, changes, signal), onSaved);
    } else {
      void action.run("create", (signal) => createPlaylist(accessToken, name.trim(), description.trim() || null, signal),
        onSaved);
    }
  }

  return (
    <Dialog title={playlist ? "Sửa playlist" : "Tạo playlist"} onDismiss={onDismiss} busy={busy}>
      <form className="playlist-form" onSubmit={submit}>
        <div className="media-field">
          <label htmlFor={nameId}>Tên playlist</label>
          <input id={nameId} value={name} maxLength={255} disabled={busy} aria-required="true"
            aria-invalid={fieldError || undefined} aria-describedby={fieldError ? `${nameId}-error` : undefined}
            onChange={(event) => {
              setName(event.currentTarget.value);
              setNameError(false);
              action.clearFailure();
            }} />
          {fieldError && <p id={`${nameId}-error`} className="media-inline-error" role="alert">
            Nhập tên playlist từ 1 đến 255 ký tự.
          </p>}
        </div>
        <label className="media-field">
          <span>Mô tả</span>
          <textarea rows={3} value={description} disabled={busy}
            onChange={(event) => setDescription(event.currentTarget.value)} />
        </label>
        {action.failure && !fieldError && <p className="media-inline-error" role="alert">{action.failure.message}</p>}
        <footer className="media-dialog-actions">
          <button className="media-button" type="button" onClick={onDismiss} disabled={busy}>Hủy</button>
          <button className="media-button media-button--primary" type="submit" disabled={busy}>
            {playlist ? (busy ? "Đang lưu…" : "Lưu thay đổi") : (busy ? "Đang tạo…" : "Tạo playlist")}
          </button>
        </footer>
      </form>
      <Toast value={toast} onDismiss={dismissToast} />
    </Dialog>
  );
}

export function DeletePlaylistDialog({ playlist, dirty, accessToken, onSessionExpired, onDismiss, onDeleted }: DialogAccess & {
  playlist: Playlist;
  dirty: boolean;
  onDeleted: () => void;
}) {
  const [toast, setToast] = useState<ToastMessage | null>(null);
  const dismissToast = useCallback(() => setToast(null), []);
  const action = usePlaylistAction(onSessionExpired, setToast);
  const busy = action.busy !== null;

  return <Dialog title="Xóa playlist?" onDismiss={onDismiss} busy={busy}>
    <div className="playlist-form">
      <p>Xóa <strong>{playlist.name}</strong> cùng các mục trong playlist này?</p>
      {dirty && <p>Thứ tự đang chỉnh sửa sẽ bị bỏ.</p>}
      {action.failure && <p role="alert" className="media-inline-error">{action.failure.message}</p>}
      <footer className="media-dialog-actions">
        <button className="media-button" type="button" onClick={onDismiss} disabled={busy} autoFocus>Hủy</button>
        <button className="media-button playlist-delete-button" type="button" disabled={busy}
          onClick={() => void action.run("delete", (signal) => deletePlaylist(accessToken, playlist.playlistId, signal),
            onDeleted)}>{busy ? "Đang xóa…" : "Xóa playlist"}</button>
      </footer>
    </div>
    <Toast value={toast} onDismiss={dismissToast} />
  </Dialog>;
}

export function AddPlaylistMediaDialog({ accessToken, playlistId, onSessionExpired, onDismiss, onAdded }: DialogAccess & {
  playlistId: string;
  onAdded: (item: PlaylistItem) => void;
}) {
  const [query, setQuery] = useState({ keyword: "", page: 0 });
  const [toast, setToast] = useState<ToastMessage | null>(null);
  const dismissToast = useCallback(() => setToast(null), []);
  const action = usePlaylistAction(onSessionExpired, setToast);
  const load = useCallback((signal: AbortSignal) =>
    requestMediaPage(accessToken, { ...query, mediaType: "", processingStatus: "READY" }, signal),
  [accessToken, query]);
  const media = useApiQuery(load, onSessionExpired, 180);
  const page = media.state.status === "ready" ? media.state.data : null;
  const pageControls = page ?? (media.state.status === "loading" ? media.previousData : undefined);
  const busy = action.busy !== null;

  return (
    <Dialog title="Thêm media vào playlist" onDismiss={onDismiss} busy={busy}>
      <div className="playlist-form">
        <label className="media-field">
          <span>Tìm theo tên tệp</span>
          <input type="search" maxLength={255} value={query.keyword} disabled={busy}
            onChange={(event) => setQuery({ keyword: event.currentTarget.value, page: 0 })} />
        </label>
        {media.state.status === "loading" && <PlaylistSkeleton label="Đang tải media sẵn sàng" />}
        {media.state.status === "error" && <div className="media-feedback" role="alert">
          <p>{mediaErrorMessage(media.state.error, "list")}</p>
          <button className="media-button" type="button" onClick={media.refresh}>Thử lại</button>
        </div>}
        {page && (page.items.length ? <ul className="playlist-picker">
          {page.items.map((file) => <li key={file.mediaId} className="playlist-picker-row">
            <div className="playlist-file">
              <strong>{file.originalName}</strong>
              <span>{mediaTypes[file.mediaType]}</span>
            </div>
            <button className="media-button" type="button" disabled={busy}
              aria-label={`Thêm ${file.originalName}`}
              onClick={() => void action.run("add",
                (signal) => addPlaylistItem(accessToken, playlistId, file.mediaId, signal), onAdded)}>Thêm</button>
          </li>)}
        </ul> : <p className="playlist-empty">
          {query.keyword.trim() ? "Không tìm thấy tệp sẵn sàng khớp tên." : "Chưa có tệp media sẵn sàng."}
        </p>)}
        {pageControls && <PlaylistPager page={pageControls} label="Phân trang media sẵn sàng"
          disabled={!page || busy} onPage={(next) => setQuery({ ...query, page: next })} />}
        {action.failure && <p className="media-inline-error" role="alert">{action.failure.message}</p>}
        {busy && <p role="status">Đang thêm media…</p>}
      </div>
      <Toast value={toast} onDismiss={dismissToast} />
    </Dialog>
  );
}

export function PlaylistSkeleton({ label }: { label: string }) {
  return (
    <div className="playlist-skeleton" role="status" aria-label={label}>
      {[1, 2, 3].map((row) => <span key={row} className="media-skeleton media-skeleton--name" aria-hidden="true" />)}
    </div>
  );
}
