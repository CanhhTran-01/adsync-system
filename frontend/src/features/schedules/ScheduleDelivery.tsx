import { useCallback, useMemo, useState } from "react";
import { loadInBatches } from "../../api/loadInBatches";
import { ApiRequestError } from "../../api/request";
import type { WorkspaceAccess } from "../../api/useApiAction";
import { useApiQuery } from "../../api/useApiQuery";
import { PanelFeedback, PanelSkeleton } from "../../components/PanelFeedback";
import { requestCommand } from "../devices/api";
import type { DeviceCommand } from "../devices/api";
import { DevicePager } from "../devices/DeviceList";
import type { ScheduleCommand } from "./api";
import { ScheduleName } from "./ScheduleEntries";
import { useScheduleLabels } from "./useScheduleLabels";

const deliveryLabels = {
  PENDING: { text: "Đang chờ gửi", tone: "pending" },
  SENT: { text: "Đang chờ ACK", tone: "pending" },
  ACKNOWLEDGED: { text: "Đã nhận ACK", tone: "ok" },
  FAILED: { text: "Gửi lịch thất bại", tone: "error" },
  EXPIRED: { text: "Lệnh đã hết hạn", tone: "error" },
} satisfies Record<DeviceCommand["status"], { text: string; tone: string }>;

type Delivery = ScheduleCommand & { status?: DeviceCommand["status"] };
const poll = {
  interval: 4000,
  while: (items: Delivery[]) => items.some(({ status }) => status === "PENDING" || status === "SENT"),
};
const pageSize = 12;

export function ScheduleDelivery({ commands, ...access }: WorkspaceAccess & { commands: ScheduleCommand[] }) {
  const [page, setPage] = useState(0);
  const items = useMemo(() => commands.slice(page * pageSize, (page + 1) * pageSize), [commands, page]);
  const labels = useScheduleLabels(access, items);
  const load = useCallback((signal: AbortSignal) => loadInBatches(items, signal, async (command): Promise<Delivery> => {
    try {
      const response = await requestCommand(access.accessToken, command.deviceId, command.commandId, signal);
      return { ...command, status: response.status };
    } catch (error) {
      if (signal.aborted || (error instanceof ApiRequestError && error.status === 401)) throw error;
      return command;
    }
  }), [access.accessToken, items]);
  const { state, refresh } = useApiQuery(load, access.onSessionExpired, 0, poll);

  return <section className="operations-panel" aria-labelledby="schedule-delivery-title">
    <header className="operations-panel-header">
      <h3 id="schedule-delivery-title">Xác nhận từ thiết bị</h3>
      <button className="media-button" type="button" disabled={state.status === "loading"} onClick={refresh}>
        Tải lại ACK
      </button>
    </header>
    {state.status === "loading" && <PanelSkeleton label="Đang tải trạng thái ACK" />}
    {state.status === "error" && <PanelFeedback message="Không tải được trạng thái ACK." retry={refresh} />}
    {state.status === "ready" && (state.data.length === 0
      ? <PanelFeedback message="Phiên bản này chưa có lệnh gửi đến thiết bị." />
      : <div className="operations-table-scroll" tabIndex={0} role="region" aria-label="Bảng xác nhận lịch">
        <table className="operations-table">
          <thead><tr><th scope="col">Thiết bị</th><th scope="col">Mã lệnh</th><th scope="col">Trạng thái</th></tr></thead>
          <tbody>{state.data.map(({ commandId, deviceId, status }) => <tr key={commandId}>
            <th scope="row"><ScheduleName id={deviceId} labels={labels} /></th>
            <td><code>{commandId}</code></td>
            <td>{status ? <span className="device-status" data-tone={deliveryLabels[status].tone}>
              {deliveryLabels[status].text}
            </span> : <span className="device-status" data-tone="error">Không đọc được trạng thái</span>}</td>
          </tr>)}</tbody>
        </table>
      </div>)}
    <DevicePager page={{ items, page, size: pageSize, totalElements: commands.length,
      totalPages: Math.ceil(commands.length / pageSize) }} disabled={state.status === "loading"}
      label="Phân trang xác nhận thiết bị" onPage={setPage} />
  </section>;
}
