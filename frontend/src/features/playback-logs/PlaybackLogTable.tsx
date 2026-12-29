import { vietnamFormatter } from "../../vietnamTime.ts";
import type { PlaybackLabels, PlaybackLog } from "./api";

const clock = vietnamFormatter({ timeStyle: "medium" });
const calendar = vietnamFormatter({ dateStyle: "short" });

function PlaybackTime({ value }: { value: string }) {
  const date = new Date(value);
  return <time className="playback-time" dateTime={value}>
    <span>{clock.format(date)}</span>
    <small>{calendar.format(date)}</small>
  </time>;
}

function PlaybackResult({ result }: { result: string }) {
  switch (result) {
    case "COMPLETED": return <span className="device-status" data-tone="ok">Hoàn tất</span>;
    case "FAILED": return <span className="device-status" data-tone="error">Thất bại</span>;
    case "INTERRUPTED": return <span className="device-status" data-tone="pending">Gián đoạn</span>;
    default: return <span className="device-status">{result}</span>;
  }
}

export function PlaybackLogTable({ items, labels, loading, skeletonRows = 6 }: {
  items: PlaybackLog[];
  labels: PlaybackLabels;
  loading: boolean;
  skeletonRows?: number;
}) {
  return <>
    {loading && <span className="playback-sr-only" role="status">Đang tải nhật ký phát</span>}
    <div className="playback-table-scroll" tabIndex={0} role="region" aria-label="Bảng nhật ký phát">
      <table className="playback-table">
        <thead><tr>
          <th scope="col">Thiết bị</th>
          <th scope="col">Kết quả</th>
          <th scope="col" aria-sort="descending">Bắt đầu</th>
          <th scope="col">Media</th>
          <th scope="col">Kết thúc</th>
          <th scope="col">Nhận lúc</th>
        </tr></thead>
        <tbody>{loading
          ? Array.from({ length: skeletonRows }, (_, row) => <tr key={row} aria-hidden="true">
            {[0, 1, 2, 3, 4, 5].map((column) => <td key={column}>
              <span className="media-skeleton" />
            </td>)}
          </tr>)
          : items.map((log) => {
            const device = labels.devices.get(log.deviceId);
            const mediaName = log.mediaId ? labels.media.get(log.mediaId) : undefined;
            return <tr key={log.playbackLogId}>
              <th scope="row">{device
                ? <><strong>{device.name}</strong><code>{device.deviceCode}</code></>
                : <code>{log.deviceId}</code>}</th>
              <td><PlaybackResult result={log.result} /></td>
              <td><PlaybackTime value={log.startedAt} /></td>
              <td>{mediaName ?? (log.mediaId ? <code>{log.mediaId}</code> : "—")}</td>
              <td><PlaybackTime value={log.endedAt} /></td>
              <td><PlaybackTime value={log.receivedAt} /></td>
            </tr>;
          })}</tbody>
      </table>
    </div>
  </>;
}
