import { useCallback, useState } from "react";
import { useApiQuery } from "../../api/useApiQuery";
import type { ToastMessage } from "../../components/Toast";
import { mediaErrorMessage, mediaStatuses, mediaTypes, requestMediaPage } from "./api";
import type { MediaQuery, MediaStatus, MediaType } from "./api";
import { MediaDetailDialog } from "./MediaDetailDialog";
import { MediaTable } from "./MediaTable";
import { MediaUploadDialog } from "./MediaUploadDialog";
import "./media.css";

const initialQuery: MediaQuery = { keyword: "", mediaType: "", processingStatus: "", page: 0 };
const formatCount = new Intl.NumberFormat("vi-VN");

type LibraryProps = {
  accessToken: string;
  canUpload: boolean;
  onSessionExpired: () => void;
  onToast: (toast: ToastMessage) => void;
};

export function MediaLibrary({ accessToken, canUpload, onSessionExpired, onToast }: LibraryProps) {
  const [query, setQuery] = useState(initialQuery);
  const [showUpload, setShowUpload] = useState(false);
  const [selectedMediaId, setSelectedMediaId] = useState<string | null>(null);
  const load = useCallback((signal: AbortSignal) => requestMediaPage(accessToken, query, signal), [accessToken, query]);
  const library = useApiQuery(load, onSessionExpired, 180);
  const filtered = Boolean(query.keyword.trim() || query.mediaType || query.processingStatus);
  const page = library.state.status === "ready" ? library.state.data : null;
  const pageControls = page ?? (library.state.status === "loading" ? library.previousData : undefined);

  function updateFilters(filters: Partial<Omit<MediaQuery, "page">>) {
    setQuery((current) => ({ ...current, ...filters, page: 0 }));
  }

  function uploaded() {
    setShowUpload(false);
    setQuery((current) => ({ ...current, page: 0 }));
    library.refresh();
    onToast({ tone: "success", message: "Đã tải tệp lên thư viện." });
  }

  return (
    <section className="media-library" aria-label="Danh sách tệp media">
      <div className="media-toolbar">
        <div className="media-toolbar-search media-field">
          <label htmlFor="media-keyword">Tìm theo tên</label>
          <input id="media-keyword" type="search" maxLength={255} placeholder="Nhập tên tệp"
            value={query.keyword} onChange={(event) => updateFilters({ keyword: event.currentTarget.value })} />
        </div>
        <div className="media-field">
          <label htmlFor="media-type">Loại tệp</label>
          <select id="media-type" value={query.mediaType}
            onChange={(event) => updateFilters({ mediaType: event.currentTarget.value as MediaType | "" })}>
            <option value="">Tất cả loại</option>
            {Object.entries(mediaTypes).map(([value, text]) => <option key={value} value={value}>{text}</option>)}
          </select>
        </div>
        <div className="media-field">
          <label htmlFor="media-status">Trạng thái</label>
          <select id="media-status" value={query.processingStatus}
            onChange={(event) => updateFilters({ processingStatus: event.currentTarget.value as MediaStatus | "" })}>
            <option value="">Tất cả trạng thái</option>
            {Object.entries(mediaStatuses).map(([value, text]) => <option key={value} value={value}>{text}</option>)}
          </select>
        </div>
        {canUpload && <button className="media-button media-button--primary media-toolbar-upload" type="button"
          onClick={() => setShowUpload(true)}>Tải tệp lên</button>}
      </div>

      {library.state.status === "loading" && <MediaTable showUploader={!canUpload} onSelect={setSelectedMediaId} />}
      {library.state.status === "error" && <div className="media-feedback" role="alert">
        <p>{mediaErrorMessage(library.state.error, "list")}</p>
        <button className="media-button" type="button" onClick={library.refresh}>Thử lại</button>
      </div>}
      {page && (page.items.length > 0 ? <MediaTable items={page.items} showUploader={!canUpload}
        onSelect={setSelectedMediaId} /> : (
        <div className="media-feedback">
          <p>{filtered ? "Không tìm thấy tệp khớp bộ lọc." : "Chưa có tệp media."}</p>
          {filtered && <button className="media-button" type="button" onClick={() => setQuery(initialQuery)}>Xóa bộ lọc</button>}
        </div>
      ))}

      <footer className="media-pagination">
        <p aria-live="polite">{pageControls && `${formatCount.format(pageControls.totalElements)} tệp`}</p>
        {pageControls && pageControls.totalPages > 1 && <nav aria-label="Phân trang media">
          <button className="media-button" type="button" aria-disabled={!page || page.page === 0}
            onClick={() => {
              if (page && page.page > 0) setQuery({ ...query, page: page.page - 1 });
            }}>Trước</button>
          <span>Trang {formatCount.format(pageControls.page + 1)} / {formatCount.format(pageControls.totalPages)}</span>
          <button className="media-button" type="button"
            aria-disabled={!page || page.page >= page.totalPages - 1 || page.page >= 100_000}
            onClick={() => {
              if (page && page.page < Math.min(page.totalPages - 1, 100_000)) setQuery({ ...query, page: page.page + 1 });
            }}>Sau</button>
        </nav>}
      </footer>

      {showUpload && canUpload && <MediaUploadDialog accessToken={accessToken} onDismiss={() => setShowUpload(false)}
        onUploaded={uploaded} onSessionExpired={onSessionExpired} />}
      {selectedMediaId && <MediaDetailDialog mediaId={selectedMediaId} accessToken={accessToken}
        onDismiss={() => setSelectedMediaId(null)} onSessionExpired={onSessionExpired} />}
    </section>
  );
}
