import type { ApiPage } from "../../api/request";
import type { DeviceListItem, DeviceView, MqttProvisioningStatus } from "./api";

const lastSeenFormat = new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "short" });
const mqttProvisioningBadges = {
  NOT_REQUESTED: { label: "Chưa bắt đầu", tone: "neutral" },
  PENDING: { label: "Chờ cấp", tone: "pending" },
  PROVISIONED: { label: "Đã cấp", tone: "ok" },
  FAILED: { label: "Cấp thất bại", tone: "error" },
} satisfies Record<MqttProvisioningStatus, { label: string; tone: string }>;

export function DeviceList({ items, view, selected, disabled, onSelect, onSelectPage, onDevice }: {
  items: DeviceListItem[];
  view: DeviceView;
  selected: string[];
  disabled: boolean;
  onSelect: (id: string, checked: boolean) => void;
  onSelectPage: (checked: boolean) => void;
  onDevice: (device: DeviceListItem) => void;
}) {
  const reviewing = view === "pending";
  const showingStatus = view !== "available";
  const showingProvisioning = view === "catalog";

  return <div className="device-list-scroll">
    <table className="device-table">
      <thead><tr>
        {reviewing && <th scope="col"><input type="checkbox" aria-label="Chọn tất cả yêu cầu trên trang"
          checked={selected.length === items.length} disabled={disabled}
          onChange={(event) => onSelectPage(event.currentTarget.checked)} /></th>}
        <th scope="col">Thiết bị</th>
        {reviewing && <th scope="col">ID người đăng ký</th>}
        {showingStatus && <>
          <th scope="col">Đăng ký</th><th scope="col">Kết nối</th>
          {showingProvisioning && <th scope="col">Cấp tài khoản MQTT</th>}
          <th scope="col">Heartbeat gần nhất</th>
        </>}
        {!reviewing && <th scope="col" className="device-action">Thao tác</th>}
      </tr></thead>
      <tbody>{items.map((device) => {
        const details = "approvalStatus" in device ? device : null;
        const provisioning = details?.mqttProvisioningStatus
          ? mqttProvisioningBadges[details.mqttProvisioningStatus] : null;
        const approval = details?.approvalStatus === "PENDING" ? "Chờ duyệt"
          : details?.approvalStatus === "REJECTED" ? "Đã từ chối"
          : details?.operatorUserId ? "Đã duyệt" : "Còn trống";
        const actionLabel = view === "available" ? "Đăng ký" : view === "catalog" ? "Cấp token" : "Phát";
        const canPlay = details?.status === "ONLINE" && details.approvalStatus === "APPROVED";
        return <tr key={device.deviceId}>
          {reviewing && <td><input type="checkbox" aria-label={`Chọn ${device.name}`}
            checked={selected.includes(device.deviceId)} disabled={disabled}
            onChange={(event) => onSelect(device.deviceId, event.currentTarget.checked)} /></td>}
          <th scope="row"><strong>{device.name}</strong><span className="device-code">{device.deviceCode}</span></th>
          {reviewing && <td><span className="device-code">{details?.operatorUserId ?? "—"}</span></td>}
          {showingStatus && <>
            <td><span className="device-status" data-tone={details?.approvalStatus === "PENDING" ? "pending" : "neutral"}>{approval}</span></td>
            <td><span className="device-status" data-tone={details?.status === "ONLINE" ? "ok" : "neutral"}>
              {details?.status === "ONLINE" ? "Trực tuyến" : "Ngoại tuyến"}
            </span></td>
            {showingProvisioning && <td>{provisioning
              ? <span className="device-status" data-tone={provisioning.tone}>{provisioning.label}</span> : "—"}</td>}
            <td>{details?.lastSeenAt ? <time dateTime={details.lastSeenAt}>{lastSeenFormat.format(new Date(details.lastSeenAt))}</time> : "—"}</td>
          </>}
          {!reviewing && <td className="device-action"><button type="button" className="media-button"
            disabled={disabled || (view === "mine" && !canPlay)} onClick={() => onDevice(device)}>{actionLabel}</button></td>}
        </tr>;
      })}</tbody>
    </table>
  </div>;
}

export function DeviceSkeleton({ label }: { label: string }) {
  return <div className="device-skeleton" role="status" aria-label={label}>
    {[1, 2, 3].map((row) => <div className="device-skeleton-row" key={row} aria-hidden="true">
      <span className="media-skeleton" /><span className="media-skeleton" /><span className="media-skeleton" />
    </div>)}
  </div>;
}

export function DevicePager({ page, disabled, label, onPage }: {
  page: ApiPage<unknown>;
  disabled: boolean;
  label: string;
  onPage: (page: number) => void;
}) {
  if (page.totalPages < 2) return null;
  return <nav className="device-pager" aria-label={label}>
    <button type="button" className="media-button" disabled={disabled || page.page === 0}
      onClick={() => onPage(page.page - 1)}>Trước</button>
    <span>Trang {page.page + 1} / {page.totalPages}</span>
    <button type="button" className="media-button" disabled={disabled || page.page >= Math.min(100_000, page.totalPages - 1)}
      onClick={() => onPage(page.page + 1)}>Sau</button>
  </nav>;
}
