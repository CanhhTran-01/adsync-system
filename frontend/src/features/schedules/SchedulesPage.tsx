import { useCallback, useState } from "react";
import type { ActionAccess } from "../../api/useApiAction";
import { useApiQuery } from "../../api/useApiQuery";
import { PanelFeedback, PanelSkeleton } from "../../components/PanelFeedback";
import { DevicePager } from "../devices/DeviceList";
import { requestSchedules, scheduleError } from "./api";
import type { ScheduleDetail } from "./api";
import { ScheduleDetailPanel, ScheduleStatus } from "./ScheduleDetailPanel";
import { ScheduleTime } from "./ScheduleEntries";
import { ScheduleOptimizer } from "./ScheduleOptimizer";
import "./schedules.css";

export function SchedulesPage(access: ActionAccess) {
  const [page, setPage] = useState(0);
  const [active, setActive] = useState<string>();
  const [optimizing, setOptimizing] = useState(false);
  const [draft, setDraft] = useState<ScheduleDetail>();
  const load = useCallback((signal: AbortSignal) => requestSchedules(access.accessToken, page, signal),
    [access.accessToken, page]);
  const { state, previousData, refresh } = useApiQuery(load, access.onSessionExpired);
  const result = state.status === "ready" ? state.data : undefined;
  const pager = result ?? (state.status === "loading" ? previousData : undefined);
  const selectedId = active ?? pager?.items[0]?.scheduleVersionId;

  function finishDraft(created: ScheduleDetail) {
    setDraft(created);
    setOptimizing(false);
    setActive(created.scheduleVersionId);
    setPage(0);
    refresh();
    access.onToast({ tone: "success", message: `Đã tạo bản nháp phiên bản ${created.versionNumber}.` });
  }

  return <div className="schedules-page">
    <div className="operations-toolbar">
      <p className="operations-note">Tạo bản nháp, duyệt lịch và theo dõi xác nhận từ thiết bị.</p>
      <button className="media-button media-button--primary" type="button" aria-haspopup="dialog"
        onClick={() => setOptimizing(true)}>Tạo lịch bằng Timefold</button>
    </div>
    <div className="schedule-layout">
      <section className="operations-panel schedule-history" aria-labelledby="schedule-history-heading">
        <header className="operations-panel-header">
          <h2 id="schedule-history-heading">Lịch sử phiên bản</h2>
          <button className="media-button" type="button" disabled={state.status === "loading"} onClick={refresh}>
            Tải lại
          </button>
        </header>
        {state.status === "loading" && <PanelSkeleton label="Đang tải danh sách phiên bản" lines={5} />}
        {state.status === "error" && <PanelFeedback
          message={scheduleError(state.error, "Không tải được lịch sử phiên bản.")} retry={refresh} />}
        {result?.items.length === 0 && <PanelFeedback message={page === 0
          ? "Chưa có lịch phát. Tạo bản nháp đầu tiên bằng Timefold." : "Trang này không còn phiên bản."} />}
        {page > 0 && result?.items.length === 0 && <div className="operations-inset">
          <button className="media-button" type="button" onClick={() => setPage(0)}>Về trang đầu</button>
        </div>}
        {result && result.items.length > 0 && <ul className="schedule-versions">
          {result.items.map((version) => <li key={version.scheduleVersionId}>
            <button type="button" aria-pressed={selectedId === version.scheduleVersionId}
              onClick={() => setActive(version.scheduleVersionId)}>
              <span><strong>Phiên bản {version.versionNumber}</strong><ScheduleStatus value={version.status} /></span>
              <ScheduleTime value={version.createdAt} />
            </button>
          </li>)}
        </ul>}
        {pager && <DevicePager page={pager} label="Phân trang lịch sử phiên bản"
          disabled={state.status === "loading"} onPage={setPage} />}
      </section>
      {selectedId && <ScheduleDetailPanel key={selectedId} id={selectedId} {...access}
        unassigned={draft?.scheduleVersionId === selectedId ? draft.unassigned : undefined} onUpdated={refresh} />}
    </div>
    {optimizing && <ScheduleOptimizer {...access} onDismiss={() => setOptimizing(false)} onCreated={finishDraft} />}
  </div>;
}
