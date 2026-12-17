import { useCallback, useEffect, useRef, useState } from "react";
import { useApiQuery } from "../../api/useApiQuery";
import { playlistErrorMessage, requestPlaylists } from "./api";
import type { Playlist } from "./api";
import { PlaylistFormDialog, PlaylistSkeleton } from "./PlaylistDialogs";
import { PlaylistPanel } from "./PlaylistEditor";
import { PlaylistPager } from "./PlaylistPager";
import type { PlaylistAccess } from "./usePlaylistAction";
import "./playlist.css";

export function PlaylistLibrary({ canEdit, ...access }: PlaylistAccess & { canEdit: boolean }) {
  const { accessToken, onSessionExpired, onToast } = access;
  const [currentPage, setCurrentPage] = useState(0);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [draft, setDraft] = useState<string[] | null>(null);
  const [creating, setCreating] = useState(false);
  const detailPanel = useRef<HTMLElement>(null);
  const load = useCallback((signal: AbortSignal) => requestPlaylists(accessToken, currentPage, signal),
    [accessToken, currentPage]);
  const library = useApiQuery(load, onSessionExpired);
  const page = library.state.status === "ready" ? library.state.data : null;
  const pageControls = page ?? (library.state.status === "loading" ? library.previousData : undefined);
  const activeId = selectedId ?? page?.items[0]?.playlistId;
  const hasDraft = draft !== null;

  useEffect(() => {
    if (!hasDraft) return;
    function preventDiscard(event: BeforeUnloadEvent) {
      event.preventDefault();
      event.returnValue = true;
    }
    window.addEventListener("beforeunload", preventDiscard);
    return () => window.removeEventListener("beforeunload", preventDiscard);
  }, [hasDraft]);

  function selectPlaylist(id: string) {
    if (id !== activeId) {
      if (hasDraft && !window.confirm("Bỏ thay đổi thứ tự chưa lưu?")) return;
      setDraft(null);
      setSelectedId(id);
    }
    if (window.matchMedia("(max-width: 740px)").matches) {
      detailPanel.current?.scrollIntoView({ block: "start" });
    }
  }

  function created(playlist: Playlist) {
    setCreating(false);
    setSelectedId(hasDraft ? activeId ?? null : playlist.playlistId);
    setCurrentPage(0);
    library.refresh();
    onToast({ tone: "success", message: "Đã tạo playlist." });
  }

  function updated(playlist: Playlist) {
    setSelectedId(playlist.playlistId);
    library.refresh();
    onToast({ tone: "success", message: "Đã lưu playlist." });
  }

  function deleted(playlistId: string) {
    const remaining = page?.items.filter((playlist) => playlist.playlistId !== playlistId);
    setSelectedId(remaining?.[0]?.playlistId ?? null);
    setDraft(null);
    if (remaining?.length === 0 && currentPage > 0) setCurrentPage(currentPage - 1);
    library.refresh();
    onToast({ tone: "success", message: "Đã xóa playlist." });
  }

  return (
    <div className="playlist-workspace">
      <section className="playlist-card" aria-label="Danh sách playlist">
        <header className="playlist-panel-header playlist-list-header">
          <span aria-live="polite">{pageControls ? `${pageControls.totalElements} playlist` : "Danh sách playlist"}</span>
          {canEdit && <button className="media-button media-button--primary" type="button"
            onClick={() => setCreating(true)}>Tạo playlist</button>}
        </header>
        {library.state.status === "loading" && <PlaylistSkeleton label="Đang tải danh sách playlist" />}
        {library.state.status === "error" && <div className="media-feedback" role="alert">
          <p>{playlistErrorMessage(library.state.error, "list")}</p>
          <button className="media-button" type="button" onClick={library.refresh}>Thử lại</button>
        </div>}
        {page && (page.items.length ? <ul className="playlist-list">
          {page.items.map((playlist) => <li key={playlist.playlistId}>
            <button type="button" aria-current={playlist.playlistId === activeId || undefined}
              onClick={() => selectPlaylist(playlist.playlistId)}>
              <strong>{playlist.name}</strong>
              {playlist.description && <span>{playlist.description}</span>}
            </button>
          </li>)}
        </ul> : <p className="playlist-empty">Chưa có playlist.</p>)}
        {pageControls && <PlaylistPager page={pageControls} disabled={!page} label="Phân trang playlist"
          onPage={(next) => {
            setSelectedId(activeId ?? null);
            setCurrentPage(next);
          }} />}
      </section>
      {activeId && <section ref={detailPanel} className="playlist-card playlist-detail" aria-label="Chi tiết playlist">
        <PlaylistPanel key={activeId} {...access} playlistId={activeId} canEdit={canEdit} draft={draft} onDraft={setDraft}
          onUpdated={updated} onDeleted={deleted} />
      </section>}
      {creating && canEdit && <PlaylistFormDialog accessToken={accessToken} onSessionExpired={onSessionExpired}
        onDismiss={() => setCreating(false)} onSaved={created} />}
    </div>
  );
}
