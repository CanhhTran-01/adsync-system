import { vietnamFormatter } from "../../vietnamTime.ts";
import type { ApiPage } from "../../api/request";
import type { Device, MqttProvisioningStatus } from "./api";

const lastSeenFormat = vietnamFormatter({ dateStyle: "short", timeStyle: "short" });
const mqttProvisioningBadges = {
  NOT_REQUESTED: { label: "Chưa bắt đầu", tone: "neutral" },
  PENDING: { label: "Chờ cấp", tone: "pending" },
  PROVISIONED: { label: "Đã cấp", tone: "ok" },
  FAILED: { label: "Cấp thất bại", tone: "error" },
} satisfies Record<MqttProvisioningStatus, { label: string; tone: string }>;

export type DeviceAction = { type: "edit" | "assign" | "unassign" | "token" | "play"; device: Device };

export function DeviceList({ items, isAdmin, onAction }: {
  items: Device[];
  isAdmin: boolean;
  onAction: (action: DeviceAction) => void;
}) {
  return <div className="device-list-scroll">
    <table className="device-table">
      <thead><tr>
        <th scope="col">Thiết bị</th>
        {isAdmin && <th scope="col">Người được gán</th>}
        <th scope="col">Kết nối</th>
        {isAdmin && <th scope="col">Cấp tài khoản MQTT</th>}
        <th scope="col">Heartbeat gần nhất</th>
        <th scope="col" className="device-action">Thao tác</th>
      </tr></thead>
      <tbody>{items.map((device) => {
        const provisioning = device.mqttProvisioningStatus
          ? mqttProvisioningBadges[device.mqttProvisioningStatus] : null;
        const online = device.status === "ONLINE";
        return <tr key={device.deviceId}>
          <th scope="row"><strong>{device.name}</strong><span className="device-code">{device.deviceCode}</span></th>
          {isAdmin && <td>{device.operatorUserId && device.operatorDisplayName?.trim()
            ? <strong className="device-operator">{device.operatorDisplayName}</strong>
            : <span className="device-status" data-tone={device.operatorUserId ? "ok" : "neutral"}>
              {device.operatorUserId ? "Đã gán" : "Chưa gán"}
            </span>}</td>}
          <td><span className="device-status" data-tone={online ? "ok" : "neutral"}>
            {online ? "Trực tuyến" : "Ngoại tuyến"}
          </span></td>
          {isAdmin && <td>{provisioning
            ? <span className="device-status" data-tone={provisioning.tone}>{provisioning.label}</span> : "—"}</td>}
          <td>{device.lastSeenAt ? <time dateTime={device.lastSeenAt}>
            {lastSeenFormat.format(new Date(device.lastSeenAt))}
          </time> : "—"}</td>
          <td className="device-action">{isAdmin ? <div className="device-row-actions">
            <button type="button" className="media-button"
              onClick={() => onAction({ type: "edit", device })}>Chỉnh sửa</button>
            {device.operatorUserId
              ? <button type="button" className="media-button"
                onClick={() => onAction({ type: "unassign", device })}>Bỏ gán</button>
              : <button type="button" className="media-button"
                onClick={() => onAction({ type: "assign", device })}>Gán thiết bị</button>}
            <button type="button" className="media-button"
              onClick={() => onAction({ type: "token", device })}>Cấp token</button>
          </div> : <button type="button" className="media-button" disabled={!online}
            onClick={() => onAction({ type: "play", device })}>Phát</button>}</td>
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
