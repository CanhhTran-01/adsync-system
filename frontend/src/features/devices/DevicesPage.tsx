import { useCallback, useState } from "react";
import { useApiQuery } from "../../api/useApiQuery";
import { deviceErrorMessage, registerDevice, requestDevices, reviewDevices } from "./api";
import type { DeviceListItem, DeviceView, ReviewDecision } from "./api";
import { AddDeviceDialog, DeviceTokenDialog } from "./DeviceSetupDialogs";
import { DeviceList, DevicePager, DeviceSkeleton } from "./DeviceList";
import { DevicePlayDialog } from "./DevicePlayDialog";
import { useDeviceAction } from "./useDeviceAction";
import type { DeviceAccess } from "./useDeviceAction";
import "./devices.css";

const viewLabels = {
  catalog: "Danh mục thiết bị",
  pending: "Yêu cầu chờ duyệt",
  available: "Thiết bị còn trống",
  mine: "Thiết bị của tôi",
} satisfies Record<DeviceView, string>;
const emptyMessages = {
  catalog: "Chưa có thiết bị trong danh mục.",
  pending: "Không có yêu cầu chờ duyệt.",
  available: "Hiện chưa có thiết bị còn trống.",
  mine: "Bạn chưa gửi yêu cầu đăng ký thiết bị nào.",
} satisfies Record<DeviceView, string>;
const deviceStatusPoll = { interval: 5000 };

type Modal = { type: "add" } | { type: "token" | "play"; device: DeviceListItem };

export function DevicesPage({ isAdmin, ...access }: DeviceAccess & { isAdmin: boolean }) {
  const { accessToken, onSessionExpired, onToast } = access;
  const [view, setView] = useState<DeviceView>(isAdmin ? "catalog" : "available");
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState<string[]>([]);
  const [modal, setModal] = useState<Modal>();
  const load = useCallback((signal: AbortSignal) => requestDevices(accessToken, view, page, signal),
    [accessToken, view, page]);
  const { state, refresh } = useApiQuery(load, onSessionExpired, 0, view === "mine" ? deviceStatusPoll : undefined);
  const action = useDeviceAction(access);
  const shownIds = state.status === "ready" ? state.data.items.map((device) => device.deviceId) : [];
  const selection = selected.filter((id) => shownIds.includes(id));
  const views: DeviceView[] = isAdmin ? ["catalog", "pending"] : ["available", "mine"];

  function changePage(next: number) {
    setSelected([]);
    action.clearError();
    setPage(next);
  }

  function refreshList() {
    changePage(0);
    refresh();
  }

  function review(decision: ReviewDecision) {
    void action.run((signal) => reviewDevices(accessToken, selection, decision, signal), (reviewed) => {
      const verb = decision === "approve" ? "duyệt" : "từ chối";
      onToast({ tone: "success", message: `Đã ${verb} ${reviewed.length} yêu cầu.` });
      refreshList();
    }, "Không xử lý được yêu cầu đăng ký.");
  }

  function actOn(device: DeviceListItem) {
    if (view === "catalog" || view === "mine") {
      setModal({ type: view === "catalog" ? "token" : "play", device });
    } else if (view === "available") {
      void action.run((signal) => registerDevice(accessToken, device.deviceId, signal), () => {
        onToast({ tone: "success", message: "Đã gửi yêu cầu đăng ký. Xem trong Thiết bị của tôi." });
        refreshList();
      }, "Không gửi được yêu cầu đăng ký.");
    }
  }

  return <section className="devices-section" aria-label="Quản lý thiết bị">
    <div className="device-toolbar">
      <div role="group" aria-label="Danh sách thiết bị" className="device-views">
        {views.map((item) => <button key={item} type="button" className="media-button"
          aria-pressed={view === item} disabled={action.busy}
          onClick={() => { if (item !== view) { changePage(0); setView(item); } }}>{viewLabels[item]}</button>)}
      </div>
      <div className="device-tools">
        <a className="media-button" href="/simulator/index.html" target="_blank" rel="noopener"
          aria-label="Mở Simulator trong tab mới">Mở Simulator</a>
        <button type="button" className="media-button" disabled={action.busy || state.status === "loading"}
          onClick={() => { action.clearError(); refresh(); }}>Tải lại</button>
        {isAdmin && <button type="button" className="media-button media-button--primary"
          disabled={action.busy} onClick={() => setModal({ type: "add" })}>Thêm thiết bị</button>}
      </div>
    </div>
    {state.status === "ready" && view === "pending" && shownIds.length > 0 && <div className="device-review">
      <span role="status">Đã chọn {selection.length} yêu cầu</span>
      <button className="media-button media-button--primary" type="button" onClick={() => review("approve")}
        disabled={action.busy || selection.length === 0}>Duyệt</button>
      <button className="media-button" type="button" onClick={() => review("reject")}
        disabled={action.busy || selection.length === 0}>Từ chối</button>
    </div>}
    {action.errorMessage && <p className="device-error" role="alert">{action.errorMessage}</p>}
    <div className="device-panel" aria-busy={state.status === "loading" || action.busy}>
      {state.status === "loading" && <DeviceSkeleton label="Đang tải danh sách thiết bị" />}
      {state.status === "error" && <p className="device-error" role="alert">
        {deviceErrorMessage(state.error, "Không tải được danh sách thiết bị. Hãy thử tải lại.")}
      </p>}
      {state.status === "ready" && (state.data.items.length === 0 ? <div className="device-empty">
        {page === 0 ? emptyMessages[view] : <button type="button" className="media-button" onClick={refreshList}>Về trang đầu</button>}
      </div> : <>
        <DeviceList items={state.data.items} view={view} selected={selection} disabled={action.busy}
          onSelect={(id, checked) => setSelected((previous) => checked ? [...previous, id] : previous.filter((item) => item !== id))}
          onSelectPage={(checked) => setSelected(checked ? shownIds : [])} onDevice={actOn} />
        <DevicePager page={state.data} disabled={action.busy} label="Trang thiết bị" onPage={changePage} />
      </>)}
    </div>
    {modal?.type === "add" && <AddDeviceDialog access={access} onDismiss={() => setModal(undefined)}
      onAdded={() => { setView("catalog"); refreshList(); setModal(undefined); }} />}
    {modal?.type === "token" && <DeviceTokenDialog device={modal.device} access={access} onDismiss={() => setModal(undefined)} />}
    {modal?.type === "play" && <DevicePlayDialog device={modal.device} access={access} onDismiss={() => setModal(undefined)} />}
  </section>;
}
