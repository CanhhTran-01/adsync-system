import { vietnamFormatter } from "../../vietnamTime.ts";
import { useMemo, useState } from "react";
import type { WorkspaceAccess } from "../../api/useApiAction";
import { PanelFeedback } from "../../components/PanelFeedback";
import { DevicePager } from "../devices/DeviceList";
import type { ScheduleDetail } from "./api";
import { useScheduleLabels } from "./useScheduleLabels";
import type { ScheduleLabels } from "./useScheduleLabels";

const pageSize = 12;
const date = vietnamFormatter({ dateStyle: "short", timeStyle: "medium" });
const count = new Intl.NumberFormat("vi-VN");
type EntryView = "scheduled" | "parallel" | "unassigned";

export function ScheduleTime({ value }: { value: string }) {
  return <time dateTime={value}>{date.format(new Date(value))}</time>;
}

export function ScheduleName({ id, labels }: { id: string; labels: ScheduleLabels }) {
  return labels.has(id) ? <>{labels.get(id)}</> : <code>{id}</code>;
}

export function ScheduleEntries({ schedule, ...access }: WorkspaceAccess & { schedule: ScheduleDetail }) {
  const [pageIndex, setPageIndex] = useState(0);
  const [selectedView, setSelectedView] = useState<EntryView>("scheduled");
  const [device, setDevice] = useState("");
  const parallelEntries = useMemo(() => schedule.entries.filter((entry) => entry.overlapsOtherDevice),
    [schedule.entries]);
  const view = selectedView === "parallel" && parallelEntries.length === 0 ? "scheduled" : selectedView;
  const unassigned = view === "unassigned";
  const rows = view === "parallel" ? parallelEntries : unassigned ? schedule.unassigned ?? [] : schedule.entries;
  const deviceIds = useMemo(() => [...new Set(rows.map((row) => row.deviceId))], [rows]);
  const filtered = useMemo(() => device ? rows.filter((entry) => entry.deviceId === device) : rows, [rows, device]);
  const totalPages = Math.ceil(filtered.length / pageSize);
  const page = Math.min(pageIndex, Math.max(0, totalPages - 1));
  const items = useMemo(() => filtered.slice(page * pageSize, (page + 1) * pageSize), [filtered, page]);
  const labelTargets = useMemo(() => [...items, ...deviceIds.map((deviceId) => ({ deviceId }))], [deviceIds, items]);
  const labels = useScheduleLabels(access, labelTargets);

  function selectView(next: EntryView) {
    setSelectedView(next);
    setDevice("");
    setPageIndex(0);
  }

  return <section className="operations-panel" aria-labelledby="schedule-entries-title">
    <header className="operations-panel-header">
      <h3 id="schedule-entries-title">Lượt phát theo thiết bị</h3>
      <div className="operations-actions">
        <label className="schedule-device-filter">Thiết bị
          <select value={device} onChange={(event) => { setPageIndex(0); setDevice(event.currentTarget.value); }}>
            <option value="">Tất cả thiết bị</option>
            {deviceIds.map((id) => <option key={id} value={id}>{labels.get(id) ?? id}</option>)}
          </select>
        </label>
      </div>
    </header>
    {(schedule.unassigned || parallelEntries.length > 0) && <div className="schedule-entry-tabs" role="group" aria-label="Nhóm lượt phát">
      <button className="media-button" type="button" aria-pressed={view === "scheduled"}
        onClick={() => selectView("scheduled")}>
        Đã xếp lịch ({count.format(schedule.entries.length)})
      </button>
      {parallelEntries.length > 0 && <button className="media-button" type="button" aria-pressed={view === "parallel"}
        onClick={() => selectView("parallel")}>
        Phát đồng thời ({count.format(parallelEntries.length)})
      </button>}
      {schedule.unassigned && <button className="media-button" type="button" aria-pressed={unassigned}
        onClick={() => selectView("unassigned")}>
        Chưa xếp lịch ({count.format(schedule.unassigned.length)})
      </button>}
    </div>}
    {items.length === 0 ? <PanelFeedback message={unassigned
      ? "Không có lượt phát bị bỏ trống." : "Phiên bản này chưa có lượt phát được xếp lịch."} />
      : <div className="operations-table-scroll" tabIndex={0} role="region" aria-label="Bảng lượt phát theo lịch">
        <table className="operations-table">
          <thead><tr>
            <th scope="col">Thiết bị</th><th scope="col">Chiến dịch</th><th scope="col">Media</th>
            {unassigned ? <th scope="col">Thời lượng</th> : <>
              <th scope="col" aria-sort="ascending">Bắt đầu</th><th scope="col">Kết thúc</th>
            </>}
          </tr></thead>
          <tbody>{items.map((item, index) => <tr key={"scheduleEntryId" in item
            ? item.scheduleEntryId : `${item.deviceId}-${item.playlistItemId}-${page}-${index}`}>
            <th scope="row"><ScheduleName id={item.deviceId} labels={labels} /></th>
            <td><ScheduleName id={item.campaignId} labels={labels} /></td>
            <td><ScheduleName id={item.mediaId} labels={labels} /></td>
            {"scheduleEntryId" in item ? <>
              <td><ScheduleTime value={item.startAt} /></td><td><ScheduleTime value={item.endAt} /></td>
            </> : <td>{count.format(item.durationSeconds)} giây</td>}
          </tr>)}</tbody>
        </table>
      </div>}
    <DevicePager page={{ items, page, totalElements: filtered.length, size: pageSize, totalPages }}
      disabled={false} label="Phân trang lượt phát theo lịch" onPage={setPageIndex} />
  </section>;
}
