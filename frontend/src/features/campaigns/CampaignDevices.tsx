import { useCallback, useState } from "react";
import { ApiRequestError } from "../../api/request";
import { useApiQuery } from "../../api/useApiQuery";
import { Dialog } from "../../components/Dialog";
import { Toast } from "../../components/Toast";
import { deviceErrorMessage, requestApprovedDevices, requestDevice } from "../devices/api";
import type { Device } from "../devices/api";
import { PlaylistPager } from "../playlists/PlaylistPager";
import { replaceCampaignDevices } from "./api";
import type { CampaignDetail } from "./api";
import { CampaignLoadError, CampaignSkeleton } from "./CampaignFeedback";
import { useCampaignAction } from "./useCampaignAction";
import type { CampaignAccess } from "./useCampaignAction";

const previewSize = 6;

function DeviceLabel({ device }: { device: Device }) {
  return <>
    <span className="campaign-device-name"><strong>{device.name}</strong><code>{device.deviceCode}</code></span>
    <span className="campaign-device-status" data-online={device.status === "ONLINE"}>
      {device.status === "ONLINE" ? "Trực tuyến" : "Ngoại tuyến"}
    </span>
  </>;
}

export function CampaignDeviceList({ deviceIds, access }: { deviceIds: string[]; access: CampaignAccess }) {
  const { accessToken, onSessionExpired } = access;
  const [requestedPage, setPage] = useState(0);
  const totalPages = Math.ceil(deviceIds.length / previewSize);
  const page = Math.min(requestedPage, Math.max(0, totalPages - 1));
  const load = useCallback((signal: AbortSignal) => Promise.all(
    deviceIds.slice(page * previewSize, (page + 1) * previewSize).map(async (id) => {
      try {
        return { id, device: await requestDevice(accessToken, id, signal) };
      } catch (error) {
        if (error instanceof ApiRequestError && error.status === 404) return { id, device: null };
        throw error;
      }
    }),
  ), [accessToken, deviceIds, page]);
  const devices = useApiQuery(load, onSessionExpired);

  if (deviceIds.length === 0) return <p className="campaign-empty">Chưa chọn thiết bị mục tiêu.</p>;
  return <>
    {devices.state.status === "loading" && <CampaignSkeleton label="Đang tải thiết bị mục tiêu" />}
    {devices.state.status === "error" && <CampaignLoadError
      message={deviceErrorMessage(devices.state.error, "Không tải được thông tin thiết bị mục tiêu.")}
      onRetry={devices.refresh} />}
    {devices.state.status === "ready" && <ul className="campaign-device-list">
      {devices.state.data.map(({ id, device }) => <li className="campaign-device-row" key={id}>
        {device ? <DeviceLabel device={device} /> : <span className="campaign-device-name">
          <strong>Thiết bị không còn khả dụng</strong><code>{id}</code>
        </span>}
      </li>)}
    </ul>}
    <PlaylistPager page={{ items: [], page, size: previewSize, totalElements: deviceIds.length, totalPages }}
      label="Phân trang thiết bị mục tiêu" disabled={devices.state.status === "loading"} onPage={setPage} />
  </>;
}

export function CampaignDevicesDialog({ detail, access, onDismiss, onSaved }: {
  detail: CampaignDetail;
  access: CampaignAccess;
  onDismiss: () => void;
  onSaved: () => void;
}) {
  const { accessToken, onSessionExpired } = access;
  const [selected, setSelected] = useState(() => new Set(detail.deviceIds));
  const [page, setPage] = useState(0);
  const load = useCallback((signal: AbortSignal) => requestApprovedDevices(accessToken, page, signal), [accessToken, page]);
  const devices = useApiQuery(load, onSessionExpired);
  const action = useCampaignAction(onSessionExpired);
  const result = devices.state.status === "ready" ? devices.state.data : undefined;
  const controls = result ?? (devices.state.status === "loading" ? devices.previousData : undefined);
  const changed = selected.size !== detail.deviceIds.length || detail.deviceIds.some((id) => !selected.has(id));

  function select(id: string, checked: boolean) {
    action.clearError();
    setSelected((previous) => {
      const next = new Set(previous);
      if (checked) next.add(id);
      else next.delete(id);
      return next;
    });
  }

  function save() {
    void action.run((signal) => replaceCampaignDevices(accessToken, detail.campaign.campaignId, [...selected], signal),
      onSaved, "Không lưu được thiết bị mục tiêu. Hãy thử lại.");
  }

  return <Dialog title="Chọn thiết bị mục tiêu" onDismiss={onDismiss} busy={action.busy}>
    <div className="campaign-form">
      <div className="campaign-target-toolbar">
        <p role="status">Đã chọn {selected.size} thiết bị</p>
        <button className="media-button" type="button" disabled={action.busy || selected.size === 0}
          onClick={() => { setSelected(new Set()); action.clearError(); }}>Bỏ chọn tất cả</button>
      </div>
      {devices.state.status === "loading" && <CampaignSkeleton label="Đang tải thiết bị đã duyệt" />}
      {devices.state.status === "error" && <CampaignLoadError
        message={deviceErrorMessage(devices.state.error, "Không tải được thiết bị đã duyệt.")} onRetry={devices.refresh} />}
      {result && (result.items.length ? <ul className="campaign-device-list campaign-device-picker" aria-label="Thiết bị đã duyệt">
        {result.items.map((device) => <li key={device.deviceId}>
          <label className="campaign-device-row">
            <input type="checkbox" checked={selected.has(device.deviceId)} disabled={action.busy}
              onChange={(event) => select(device.deviceId, event.currentTarget.checked)} />
            <DeviceLabel device={device} />
          </label>
        </li>)}
      </ul> : <p className="campaign-muted">{result.totalElements === 0
        ? "Tài khoản của bạn chưa có thiết bị đã duyệt." : "Trang này không còn thiết bị."}</p>)}
      {controls && <PlaylistPager page={controls} disabled={!result || action.busy}
        label="Phân trang thiết bị đã duyệt" onPage={setPage} />}
      {result && page > 0 && result.items.length === 0 && <button type="button" className="media-button"
        disabled={action.busy} onClick={() => setPage(0)}>Về trang đầu</button>}
      {action.failure && <p role="alert" className="media-inline-error">{action.failure.message}</p>}
      <footer className="media-dialog-actions">
        <button type="button" className="media-button" disabled={action.busy} onClick={onDismiss}>Hủy</button>
        <button type="button" className="media-button media-button--primary" disabled={action.busy || !changed}
          onClick={save}>{action.busy ? "Đang lưu…" : "Lưu thiết bị"}</button>
      </footer>
    </div>
    <Toast value={action.toast} onDismiss={action.dismissToast} />
  </Dialog>;
}
