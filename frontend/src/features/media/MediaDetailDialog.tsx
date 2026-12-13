import { useCallback } from "react";
import { ApiRequestError } from "../../api/request";
import { useApiQuery } from "../../api/useApiQuery";
import { Dialog } from "../../components/Dialog";
import { mediaErrorMessage, mediaTypes, requestMediaDetail } from "./api";
import type { MediaAsset } from "./api";
import { formatDuration, formatFileSize, formatUploadDate } from "./mediaFormat";
import { MediaStatusLabel } from "./MediaStatusLabel";

export function MediaDetailDialog({ accessToken, mediaId, onDismiss, onSessionExpired }: {
  accessToken: string;
  mediaId: string;
  onDismiss: () => void;
  onSessionExpired: () => void;
}) {
  const load = useCallback((signal: AbortSignal) => requestMediaDetail(accessToken, mediaId, signal),
    [accessToken, mediaId]);
  const detail = useApiQuery(load, onSessionExpired);

  return (
    <Dialog title="Chi tiết tệp" onDismiss={onDismiss}>
      {detail.state.status === "ready" && <MediaDetails asset={detail.state.data} />}
      {detail.state.status === "error" && (
        <div className="media-feedback" role="alert">
          <p>{mediaErrorMessage(detail.state.error, "detail")}</p>
          {!(detail.state.error instanceof ApiRequestError && detail.state.error.status === 404)
            && <button className="media-button" type="button" onClick={detail.refresh}>Thử lại</button>}
        </div>
      )}
      {detail.state.status === "loading" && (
        <div className="media-detail-skeleton" role="status" aria-label="Đang tải chi tiết tệp">
          {Array.from({ length: 7 }, (_, index) => <span key={index} className="media-skeleton" aria-hidden="true" />)}
        </div>
      )}
    </Dialog>
  );
}

function MediaDetails({ asset }: { asset: MediaAsset }) {
  const dimensions = asset.width && asset.height ? `${asset.width} × ${asset.height} px` : "—";
  const duration = asset.durationSeconds === null ? "—" : formatDuration(asset.durationSeconds);
  const thumbnail = asset.mediaType === "AUDIO" ? "Không áp dụng" : asset.hasThumbnail ? "Đã tạo" : "Chưa có";

  return (
    <div className="media-details">
      <div className="media-detail-name">
        <h3>{asset.originalName}</h3>
        <MediaStatusLabel status={asset.processingStatus} />
      </div>
      <dl className="media-detail-grid">
        <div><dt>Loại</dt><dd>{mediaTypes[asset.mediaType]}</dd></div>
        <div><dt>Định dạng</dt><dd><code>{asset.mimeType}</code></dd></div>
        <div><dt>Dung lượng</dt><dd>{formatFileSize(asset.fileSize)}</dd></div>
        <div><dt>Kích thước</dt><dd>{dimensions}</dd></div>
        <div><dt>Thời lượng</dt><dd>{duration}</dd></div>
        <div><dt>Ảnh thu nhỏ</dt><dd>{thumbnail}</dd></div>
        <div><dt>Ngày tải lên</dt><dd><time dateTime={asset.createdAt}>{formatUploadDate(asset.createdAt)}</time></dd></div>
        <div className="media-detail-wide"><dt>SHA-256</dt><dd><code>{asset.checksum}</code></dd></div>
      </dl>
    </div>
  );
}
