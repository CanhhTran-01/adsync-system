import { useCallback, useState } from "react";
import { useApiQuery } from "../../api/useApiQuery";
import { Dialog } from "../../components/Dialog";
import { deviceErrorMessage, requestDevices } from "../devices/api";
import type { Device } from "../devices/api";
import { DevicePager, DeviceSkeleton } from "../devices/DeviceList";

export function PlaybackDevicePicker({ accessToken, onSessionExpired, selectedId, onSelect, onDismiss,
  title = "Thiết bị lọc nhật ký" }: {
  accessToken: string;
  onSessionExpired: () => void;
  selectedId?: string;
  onSelect: (device?: Device) => void;
  onDismiss: () => void;
  title?: string;
}) {
  const [page, setPage] = useState(0);
  const load = useCallback((signal: AbortSignal) => requestDevices(accessToken, page, signal), [accessToken, page]);
  const { state, previousData, refresh } = useApiQuery(load, onSessionExpired);
  const ready = state.status === "ready" ? state.data : undefined;
  const pager = ready ?? (state.status === "loading" ? previousData : undefined);

  return <Dialog title={title} onDismiss={onDismiss}>
    <div className="playback-device-picker">
      <button type="button" className="media-button" aria-pressed={!selectedId} onClick={() => onSelect()}>
        Tất cả thiết bị
      </button>
      {state.status === "loading" && <DeviceSkeleton label="Đang tải thiết bị" />}
      {state.status === "error" && <div className="playback-feedback">
        <p role="alert">{deviceErrorMessage(state.error, "Không tải được danh sách thiết bị.")}</p>
        <button className="media-button" type="button" onClick={refresh}>Thử lại</button>
      </div>}
      {ready && (ready.items.length > 0
        ? <ul className="playback-device-options">
          {ready.items.map((device) => <li key={device.deviceId}>
            <button type="button" aria-pressed={selectedId === device.deviceId} onClick={() => onSelect(device)}>
              <strong>{device.name}</strong><code>{device.deviceCode}</code>
            </button>
          </li>)}
        </ul>
        : <div className="playback-feedback">
          <p>{page === 0 ? "Chưa có thiết bị khả dụng." : "Trang này không còn thiết bị."}</p>
          {page > 0 && <button className="media-button" type="button" onClick={() => setPage(0)}>Về trang đầu</button>}
        </div>)}
      {pager && <DevicePager page={pager} label="Phân trang danh sách thiết bị"
        disabled={!ready} onPage={setPage} />}
    </div>
  </Dialog>;
}
