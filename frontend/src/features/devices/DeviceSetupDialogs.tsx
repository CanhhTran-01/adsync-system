import { useState } from "react";
import type { FormEvent } from "react";
import { Dialog } from "../../components/Dialog";
import { addDevice, issueDeviceToken } from "./api";
import type { AvailableDevice } from "./api";
import { useDeviceAction } from "./useDeviceAction";
import type { DeviceAccess } from "./useDeviceAction";

export function AddDeviceDialog({ access, onDismiss, onAdded }: {
  access: DeviceAccess;
  onDismiss: () => void;
  onAdded: () => void;
}) {
  const action = useDeviceAction(access);
  const [invalid, setInvalid] = useState<"code" | "name">();

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    const code = String(data.get("code") ?? "").trim();
    const name = String(data.get("name") ?? "").trim();
    const field = !/^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$/.test(code) ? "code" : !name ? "name" : undefined;
    setInvalid(field);
    if (field) return;
    void action.run((signal) => addDevice(access.accessToken, code, name, signal), () => {
      access.onToast({ tone: "success", message: "Đã thêm thiết bị." });
      onAdded();
    }, "Không thêm được thiết bị.");
  }

  return <Dialog title="Thêm thiết bị" busy={action.busy} onDismiss={onDismiss}>
    <form className="device-form" onSubmit={submit}>
      <label htmlFor="new-device-code">Mã thiết bị</label>
      <input id="new-device-code" name="code" maxLength={64} required disabled={action.busy}
        aria-invalid={invalid === "code"} aria-describedby="device-code-help" />
      <span id="device-code-help" className={invalid === "code" ? "device-error" : "device-help"}>
        Dùng 1–64 ký tự. Bắt đầu bằng chữ cái hoặc số, có thể dùng dấu gạch ngang và gạch dưới.
      </span>
      <label htmlFor="new-device-name">Tên thiết bị</label>
      <input id="new-device-name" name="name" maxLength={255} required disabled={action.busy}
        aria-invalid={invalid === "name"} aria-describedby={invalid === "name" ? "device-name-error" : undefined} />
      {invalid === "name" && <p id="device-name-error" role="alert" className="device-error">Nhập tên thiết bị.</p>}
      {action.errorMessage && <p role="alert" className="device-error">{action.errorMessage}</p>}
      <div className="device-dialog-actions">
        <button className="media-button" type="button" disabled={action.busy} onClick={onDismiss}>Hủy</button>
        <button className="media-button media-button--primary" type="submit" disabled={action.busy}>
          {action.busy ? "Đang thêm…" : "Thêm thiết bị"}
        </button>
      </div>
    </form>
  </Dialog>;
}

export function DeviceTokenDialog({ device, access, onDismiss }: {
  device: AvailableDevice;
  access: DeviceAccess;
  onDismiss: () => void;
}) {
  const action = useDeviceAction(access);
  const [token, setToken] = useState<string>();
  const [copyHelp, setCopyHelp] = useState<string>();

  async function copyToken(value: string) {
    try {
      await navigator.clipboard.writeText(value);
      setCopyHelp("Đã sao chép token.");
    } catch {
      setCopyHelp("Hãy chọn và sao chép token thủ công.");
    }
  }

  return <Dialog title="Cấp token thiết bị" busy={action.busy} onDismiss={onDismiss}>
    <div className="device-form">
      <p><strong>{device.name}</strong> <span className="device-code">{device.deviceCode}</span></p>
      {token ? <>
        <p>Token chỉ hiển thị lần này. Sao chép và dán vào Simulator trước khi đóng.</p>
        <label htmlFor="issued-device-token">Token thiết bị</label>
        <input id="issued-device-token" className="device-code" value={token} readOnly spellCheck={false}
          onFocus={(event) => event.currentTarget.select()} />
        {copyHelp && <p className="device-help" role="status">{copyHelp}</p>}
        <div className="device-dialog-actions">
          <button className="media-button" type="button" onClick={onDismiss}>Đóng</button>
          <button className="media-button media-button--primary" type="button"
            onClick={() => void copyToken(token)}>Sao chép token</button>
        </div>
      </> : <>
        <p>AdSync cấp token một lần cho thiết bị này. Hãy chuẩn bị sao chép token sau khi cấp.</p>
        {action.errorMessage && <p role="alert" className="device-error">{action.errorMessage}</p>}
        <div className="device-dialog-actions">
          <button className="media-button" type="button" disabled={action.busy} onClick={onDismiss}>Hủy</button>
          <button className="media-button media-button--primary" type="button" disabled={action.busy}
            onClick={() => void action.run((signal) => issueDeviceToken(access.accessToken, device.deviceId, signal),
              (result) => setToken(result.token), "Không cấp được token cho thiết bị.")}>
            {action.busy ? "Đang cấp token…" : "Cấp token"}
          </button>
        </div>
      </>}
    </div>
  </Dialog>;
}
