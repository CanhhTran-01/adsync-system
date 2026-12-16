import { mediaTypes } from "./api";
import type { MediaAsset } from "./api";
import { formatFileSize, formatUploadDate } from "./mediaFormat";
import { MediaStatusLabel } from "./MediaStatusLabel";

export function MediaTable({ items, showUploader, onSelect }: {
  items?: MediaAsset[];
  showUploader: boolean;
  onSelect: (id: string) => void;
}) {
  return (
    <div className="media-table-container">
      {items === undefined && <span className="media-sr-only" role="status">Đang tải danh sách tệp</span>}
      <table className="media-table" aria-label="Tệp media" aria-busy={items === undefined}>
        <thead>
          <tr>
            <th scope="col">Tên tệp</th>
            <th scope="col" className="media-col-type">Loại</th>
            <th scope="col">Trạng thái</th>
            <th scope="col" className="media-col-size">Dung lượng</th>
            <th scope="col" className="media-col-date">Ngày tải lên</th>
          </tr>
        </thead>
        <tbody>
          {items ? items.map((asset) => <MediaRow key={asset.mediaId} asset={asset}
            showUploader={showUploader} onSelect={onSelect} />)
            : Array.from({ length: 4 }, (_, index) => <LoadingRow key={index} />)}
        </tbody>
      </table>
    </div>
  );
}

function MediaRow({ asset, showUploader, onSelect }: {
  asset: MediaAsset;
  showUploader: boolean;
  onSelect: (id: string) => void;
}) {
  return (
    <tr>
      <th scope="row">
        <div className="media-file-cell">
          <span className={`media-file-extension media-file-extension--${asset.mediaType.toLowerCase()}`}
            aria-hidden="true">{asset.fileExtension.toUpperCase()}</span>
          <div className="media-file-name">
            <button type="button" className="media-file-link" onClick={() => onSelect(asset.mediaId)}>
              {asset.originalName}
            </button>
            {showUploader && <span className="media-file-uploader">Tải bởi {asset.createdByName ?? asset.createdBy}</span>}
            <span className="media-small-size">{formatFileSize(asset.fileSize)}</span>
          </div>
        </div>
      </th>
      <td className="media-col-type">{mediaTypes[asset.mediaType]}</td>
      <td><MediaStatusLabel status={asset.processingStatus} /></td>
      <td className="media-col-size">{formatFileSize(asset.fileSize)}</td>
      <td className="media-col-date"><time dateTime={asset.createdAt}>{formatUploadDate(asset.createdAt)}</time></td>
    </tr>
  );
}

function LoadingRow() {
  return (
    <tr aria-hidden="true">
      <td><div className="media-file-cell"><span className="media-skeleton media-skeleton--icon" />
        <span className="media-skeleton media-skeleton--name" /></div></td>
      <td className="media-col-type"><span className="media-skeleton" /></td>
      <td><span className="media-skeleton" /></td>
      <td className="media-col-size"><span className="media-skeleton" /></td>
      <td className="media-col-date"><span className="media-skeleton" /></td>
    </tr>
  );
}
