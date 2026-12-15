import { useCallback, useState } from "react";
import { useApiQuery } from "../../api/useApiQuery";
import { Dialog } from "../../components/Dialog";
import { requestMediaPage } from "../media/api";
import { commandLabels, deviceErrorMessage, playOnDevice, requestCommand } from "./api";
import type { AvailableDevice, DeviceCommand } from "./api";
import { DevicePager, DeviceSkeleton } from "./DeviceList";
import { useDeviceAction } from "./useDeviceAction";
import type { DeviceAccess } from "./useDeviceAction";

const commandPoll = { interval: 1000, while: ({ status }: DeviceCommand) => status === "PENDING" || status === "SENT" };

export function DevicePlayDialog({ access, device, onDismiss }: {
  access: DeviceAccess;
  device: AvailableDevice;
  onDismiss: () => void;
}) {
  const action = useDeviceAction(access);
  const [command, setCommand] = useState<DeviceCommand>();

  return <Dialog title={`Phát trên ${device.name}`} busy={action.busy} onDismiss={onDismiss}>
    {command ? <CommandProgress access={access} deviceId={device.deviceId} command={command} onDismiss={onDismiss} />
      : <SelectPlaybackMedia access={access} busy={action.busy} error={action.errorMessage} onDismiss={onDismiss}
        onPlay={(mediaId) => void action.run((signal) => playOnDevice(access.accessToken, device.deviceId, mediaId, signal),
          setCommand, "Không gửi được lệnh phát.")} />}
  </Dialog>;
}

function SelectPlaybackMedia({ access, busy, error, onDismiss, onPlay }: {
  access: DeviceAccess;
  busy: boolean;
  error?: string;
  onDismiss: () => void;
  onPlay: (mediaId: string) => void;
}) {
  const [mediaType, setMediaType] = useState<"IMAGE" | "VIDEO">("IMAGE");
  const [page, setPage] = useState(0);
  const [selectedId, setSelectedId] = useState("");
  const { accessToken, onSessionExpired } = access;
  const load = useCallback((signal: AbortSignal) => requestMediaPage(accessToken,
    { keyword: "", mediaType, processingStatus: "READY", page }, signal), [accessToken, mediaType, page]);
  const { state, refresh } = useApiQuery(load, onSessionExpired);
  const canPlay = state.status === "ready" && state.data.items.some((item) => item.mediaId === selectedId);

  function changePage(next: number) {
    setSelectedId("");
    setPage(next);
  }

  return <div className="device-form">
    <label htmlFor="device-play-media-type">Loại media</label>
    <select id="device-play-media-type" value={mediaType} disabled={busy} onChange={(event) => {
      setMediaType(event.currentTarget.value === "VIDEO" ? "VIDEO" : "IMAGE");
      changePage(0);
    }}>
      <option value="IMAGE">Ảnh</option><option value="VIDEO">Video</option>
    </select>
    {state.status === "loading" && <DeviceSkeleton label="Đang tải media sẵn sàng" />}
    {state.status === "error" && <div className="device-form">
      <p role="alert" className="device-error">Không tải được danh sách media.</p>
      <button className="media-button" type="button" onClick={refresh}>Tải lại media</button>
    </div>}
    {state.status === "ready" && (state.data.items.length > 0 ? <>
      <fieldset className="device-media-list" disabled={busy}>
        <legend>Chọn media để phát</legend>
        {state.data.items.map((item) => <label key={item.mediaId}>
          <input type="radio" name="play-device-media" checked={selectedId === item.mediaId}
            onChange={() => setSelectedId(item.mediaId)} />{item.originalName}
        </label>)}
      </fieldset>
      <DevicePager page={state.data} disabled={busy} label="Trang media để phát" onPage={changePage} />
    </> : <p className="device-help">Chưa có media sẵn sàng thuộc loại này.</p>)}
    {error && <p role="alert" className="device-error">{error}</p>}
    <div className="device-dialog-actions">
      <button type="button" className="media-button" disabled={busy} onClick={onDismiss}>Hủy</button>
      <button type="button" className="media-button media-button--primary" disabled={busy || !canPlay}
        onClick={() => onPlay(selectedId)}>{busy ? "Đang gửi…" : "Gửi lệnh phát"}</button>
    </div>
  </div>;
}

function CommandProgress({ access, deviceId, command, onDismiss }: {
  access: DeviceAccess;
  deviceId: string;
  command: DeviceCommand;
  onDismiss: () => void;
}) {
  const { accessToken, onSessionExpired } = access;
  const load = useCallback((signal: AbortSignal) => requestCommand(accessToken, deviceId, command.commandId, signal),
    [accessToken, deviceId, command.commandId]);
  const { state, previousData, refresh } = useApiQuery(load, onSessionExpired, 0, commandPoll);
  const current = (state.status === "ready" ? state.data : previousData) ?? command;
  const tone = current.status === "ACKNOWLEDGED" ? "ok"
    : current.status === "EXPIRED" || current.status === "FAILED" ? "error" : "pending";

  return <div className="device-form">
    <p role="status" className="device-command" data-tone={tone}>{commandLabels[current.status]}</p>
    {state.status === "error" && <p role="alert" className="device-error">
      {deviceErrorMessage(state.error, "Không đọc được trạng thái lệnh. Hãy kiểm tra lại.")}
    </p>}
    <div className="device-dialog-actions">
      {state.status === "error" && <button className="media-button" type="button" onClick={refresh}>Kiểm tra lại</button>}
      <button className="media-button" type="button" onClick={onDismiss}>Đóng</button>
    </div>
  </div>;
}
