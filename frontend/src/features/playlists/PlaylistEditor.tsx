import { useCallback, useState } from "react";
import { useApiQuery } from "../../api/useApiQuery";
import { playlistErrorMessage, removePlaylistItem, reorderPlaylist, requestPlaylist } from "./api";
import type { Playlist, PlaylistDetail, PlaylistItem } from "./api";
import { AddPlaylistMediaDialog, DeletePlaylistDialog, PlaylistFormDialog, PlaylistSkeleton } from "./PlaylistDialogs";
import { PlaylistOrder } from "./PlaylistOrder";
import { usePlaylistAction } from "./usePlaylistAction";
import type { PlaylistAccess } from "./usePlaylistAction";

type EditorProps = PlaylistAccess & {
  canEdit: boolean;
  draft: string[] | null;
  onDraft: (items: string[] | null) => void;
  onUpdated: (playlist: Playlist) => void;
  onDeleted: (playlistId: string) => void;
};

export function PlaylistPanel({ playlistId, ...props }: EditorProps & { playlistId: string }) {
  const { accessToken, onSessionExpired, onDraft } = props;
  const load = useCallback((signal: AbortSignal) => requestPlaylist(accessToken, playlistId, signal),
    [accessToken, playlistId]);
  const { state, refresh } = useApiQuery(load, onSessionExpired);

  if (state.status === "loading") return <PlaylistSkeleton label="Đang tải chi tiết playlist" />;
  if (state.status === "error") return (
    <div className="media-feedback" role="alert">
      <p>{playlistErrorMessage(state.error, "detail")}</p>
      <button className="media-button" type="button" onClick={refresh}>Thử lại</button>
    </div>
  );

  return <PlaylistEditor {...props} detail={state.data} onReload={() => {
    onDraft(null);
    refresh();
  }} />;
}

function PlaylistEditor({ detail, accessToken, canEdit, draft, onDraft, onReload, onSessionExpired, onToast, onUpdated,
  onDeleted }: EditorProps & {
  detail: PlaylistDetail;
  onReload: () => void;
}) {
  const [savedItems, setSavedItems] = useState(detail.items);
  const [playlist, setPlaylist] = useState(detail.playlist);
  const [dialog, setDialog] = useState<"add" | "edit" | "delete" | null>(null);
  const [announcement, setAnnouncement] = useState("");
  const action = usePlaylistAction(onSessionExpired, onToast);
  const items = applyDraft(savedItems, draft);
  const dirty = !sameOrder(items, savedItems);
  const stale = action.failure?.code === "INVALID_PLAYLIST_ORDER" || action.failure?.code === "PLAYLIST_ITEM_NOT_FOUND";
  const busy = action.busy !== null;

  function move(sourceId: string, targetId: string) {
    if (!canEdit || busy || stale) return;
    const from = items.findIndex((item) => item.itemId === sourceId);
    const to = items.findIndex((item) => item.itemId === targetId);
    if (from < 0 || to < 0 || from === to) return;
    const reordered = [...items];
    const [moved] = reordered.splice(from, 1);
    reordered.splice(to, 0, moved);
    onDraft(sameOrder(reordered, savedItems) ? null : reordered.map((item) => item.itemId));
    action.clearFailure();
    setAnnouncement(`Đã chuyển ${moved.originalName} đến vị trí ${to + 1}.`);
  }

  function save() {
    if (!canEdit || !dirty || busy || stale) return;
    void action.run("reorder", (signal) =>
      reorderPlaylist(accessToken, playlist.playlistId, items.map((item) => item.itemId), signal), (updated) => {
      setSavedItems(updated.items);
      onDraft(null);
      onToast({ tone: "success", message: "Đã lưu thứ tự phát." });
    });
  }

  function remove(itemId: string) {
    if (!canEdit || busy || stale) return;
    void action.run("remove", (signal) => removePlaylistItem(accessToken, playlist.playlistId, itemId, signal), () => {
      const remaining = savedItems.filter((item) => item.itemId !== itemId);
      setSavedItems(remaining);
      if (sameOrder(applyDraft(remaining, draft), remaining)) onDraft(null);
      onToast({ tone: "success", message: "Đã gỡ mục khỏi playlist." });
    });
  }

  function added(item: PlaylistItem) {
    setSavedItems((current) => [...current, item]);
    setDialog(null);
    action.clearFailure();
    onToast({ tone: "success", message: "Đã thêm media vào playlist." });
  }

  return (
    <>
      <header className="playlist-panel-header playlist-detail-header">
        <div className="playlist-title">
          <h2>{playlist.name}</h2>
          {playlist.description && <p>{playlist.description}</p>}
          <span>{items.length} mục</span>
        </div>
        {canEdit && <div className="playlist-row-actions">
          <button className="media-button" type="button" disabled={busy || stale} onClick={() => setDialog("add")}>
            Thêm media
          </button>
          <button className="media-button" type="button" disabled={busy} onClick={() => setDialog("edit")}>
            Sửa playlist
          </button>
          <button className="media-button playlist-delete-action" type="button" disabled={busy}
            onClick={() => setDialog("delete")}>Xóa playlist</button>
        </div>}
      </header>
      {items.length ? <PlaylistOrder items={items} canEdit={canEdit} disabled={busy || stale}
        onMove={move} onRemove={remove} /> : <p className="playlist-empty">Playlist chưa có media.</p>}
      <span className="media-sr-only" role="status">{announcement}</span>
      {action.failure && <div className="playlist-action-error" role="alert">
        <p>{action.failure.message}</p>
        {stale && <button className="media-button" type="button" onClick={onReload}>Tải lại playlist</button>}
      </div>}
      {canEdit && items.length > 1 && <footer className="playlist-editor-footer">
        <p aria-live="polite">{action.busy === "reorder" ? "Đang lưu thứ tự…" :
          dirty ? "Thứ tự mới chưa được lưu." : "Kéo thả hoặc dùng nút lên, xuống để sắp xếp."}</p>
        <div className="playlist-row-actions">
          {dirty && <button className="media-button" type="button" disabled={busy}
            onClick={() => {
              onDraft(null);
              setAnnouncement("Đã khôi phục thứ tự đã lưu.");
              if (!stale) action.clearFailure();
            }}>Hoàn tác</button>}
          <button className="media-button media-button--primary" type="button"
            aria-disabled={!dirty || busy || stale} onClick={save}>Lưu thứ tự</button>
        </div>
      </footer>}
      {dialog === "add" && <AddPlaylistMediaDialog accessToken={accessToken} playlistId={playlist.playlistId}
        onSessionExpired={onSessionExpired} onDismiss={() => setDialog(null)} onAdded={added} />}
      {dialog === "edit" && <PlaylistFormDialog accessToken={accessToken} playlist={playlist}
        onSessionExpired={onSessionExpired} onDismiss={() => setDialog(null)} onSaved={(updated) => {
          setPlaylist(updated);
          setDialog(null);
          onUpdated(updated);
        }} />}
      {dialog === "delete" && <DeletePlaylistDialog accessToken={accessToken} playlist={playlist} dirty={dirty}
        onSessionExpired={onSessionExpired} onDismiss={() => setDialog(null)}
        onDeleted={() => onDeleted(playlist.playlistId)} />}
    </>
  );
}

function applyDraft(items: PlaylistItem[], draft: string[] | null) {
  if (!draft) return items;
  const remaining = new Map(items.map((item) => [item.itemId, item]));
  const ordered: PlaylistItem[] = [];
  for (const id of draft) {
    const item = remaining.get(id);
    if (item) {
      ordered.push(item);
      remaining.delete(id);
    }
  }
  return [...ordered, ...remaining.values()];
}

function sameOrder(items: PlaylistItem[], other: PlaylistItem[]) {
  return items.length === other.length && items.every((item, index) => item.itemId === other[index].itemId);
}
