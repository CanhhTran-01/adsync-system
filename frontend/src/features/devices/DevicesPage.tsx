import { useCallback, useState } from "react";
import { useApiQuery } from "../../api/useApiQuery";
import { deviceErrorMessage, requestDevices } from "./api";
import { AssignDeviceDialog, DeviceMetadataDialog, DeviceTokenDialog, UnassignDeviceDialog } from "./DeviceSetupDialogs";
import { DeviceList, DevicePager, DeviceSkeleton } from "./DeviceList";
import type { DeviceAction } from "./DeviceList";
import { DevicePlayDialog } from "./DevicePlayDialog";
import type { DeviceAccess } from "./useDeviceAction";
import "./devices.css";

const deviceStatusPoll = { interval: 5000 };

type Modal = { type: "add" } | DeviceAction;

export function DevicesPage({ isAdmin, ...access }: DeviceAccess & { isAdmin: boolean }) {
  const { accessToken, onSessionExpired } = access;
  const [page, setPage] = useState(0);
  const [modal, setModal] = useState<Modal>();
  const load = useCallback((signal: AbortSignal) => requestDevices(accessToken, page, signal),
    [accessToken, page]);
  const { state, refresh } = useApiQuery(load, onSessionExpired, 0, deviceStatusPoll);
  const dismiss = () => setModal(undefined);
  const title = isAdmin ? "Danh mục thiết bị" : "Thiết bị của tôi";
  const emptyMessage = isAdmin ? "Chưa có thiết bị trong danh mục." : "Bạn chưa được gán thiết bị.";

  function firstPage() {
    if (page === 0) refresh();
    else setPage(0);
  }

  return <section className="devices-section" aria-labelledby="device-list-title">
    <div className="device-toolbar">
      <h2 id="device-list-title">{title}</h2>
      <div className="device-tools">
        <a className="media-button" href="/simulator/simulator_1/index.html" target="_blank" rel="noopener"
          aria-label="Mở Simulator 1 trong tab mới">Simulator 1</a>
        <a className="media-button" href="/simulator/simulator_2/index.html" target="_blank" rel="noopener"
          aria-label="Mở Simulator 2 trong tab mới">Simulator 2</a>
        <button type="button" className="media-button" disabled={state.status === "loading"}
          onClick={refresh}>Tải lại</button>
        {isAdmin && <button type="button" className="media-button media-button--primary"
          onClick={() => setModal({ type: "add" })}>Thêm thiết bị</button>}
      </div>
    </div>
    <div className="device-panel" aria-busy={state.status === "loading"}>
      {state.status === "loading" && <DeviceSkeleton label="Đang tải danh sách thiết bị" />}
      {state.status === "error" && <p className="device-error" role="alert">
        {deviceErrorMessage(state.error, "Không tải được danh sách thiết bị. Hãy thử tải lại.")}
      </p>}
      {state.status === "ready" && (state.data.items.length === 0 ? <div className="device-empty">
        {page === 0 ? emptyMessage : <button type="button" className="media-button" onClick={firstPage}>Về trang đầu</button>}
      </div> : <>
        <DeviceList items={state.data.items} isAdmin={isAdmin} onAction={setModal} />
        <DevicePager page={state.data} disabled={false} label="Trang thiết bị" onPage={setPage} />
      </>)}
    </div>
    {modal?.type === "add" && isAdmin && <DeviceMetadataDialog access={access} onDismiss={dismiss}
      onSaved={() => { firstPage(); dismiss(); }} />}
    {modal?.type === "edit" && isAdmin && <DeviceMetadataDialog device={modal.device} access={access} onDismiss={dismiss}
      onSaved={() => { refresh(); dismiss(); }} />}
    {modal?.type === "assign" && <AssignDeviceDialog device={modal.device} access={access} onDismiss={dismiss}
      onAssigned={() => { refresh(); dismiss(); }} />}
    {modal?.type === "unassign" && <UnassignDeviceDialog device={modal.device} access={access} onDismiss={dismiss}
      onUnassigned={() => { refresh(); dismiss(); }} />}
    {modal?.type === "token" && <DeviceTokenDialog device={modal.device} access={access} onDismiss={dismiss} />}
    {modal?.type === "play" && <DevicePlayDialog device={modal.device} access={access} onDismiss={dismiss} />}
  </section>;
}
