import { useCallback, useMemo, useState } from "react";
import { useApiAction } from "../../api/useApiAction";
import type { ActionAccess } from "../../api/useApiAction";
import { useApiQuery } from "../../api/useApiQuery";
import { Dialog } from "../../components/Dialog";
import { PanelFeedback, PanelSkeleton } from "../../components/PanelFeedback";
import { approveSchedule, publishSchedule, requestSchedule, scheduleError, scheduleStatuses } from "./api";
import type { SchedulePublication, ScheduleVersion, UnassignedPlayback } from "./api";
import { ScheduleDelivery } from "./ScheduleDelivery";
import { ScheduleEntries, ScheduleTime } from "./ScheduleEntries";
import { assessSchedule } from "./scheduleAssessment";

const scheduleTones: Record<ScheduleVersion["status"], string> = {
  DRAFT: "pending", APPROVED: "ok", PUBLISHED: "ok", SUPERSEDED: "neutral",
};
const number = new Intl.NumberFormat("vi-VN");

export function ScheduleStatus({ value }: { value: ScheduleVersion["status"] }) {
  return <span className="device-status" data-tone={scheduleTones[value]}>{scheduleStatuses[value]}</span>;
}

export function ScheduleDetailPanel({ id, unassigned, onUpdated, ...access }: ActionAccess & {
  id: string;
  unassigned?: UnassignedPlayback[];
  onUpdated?: () => void;
}) {
  const [confirming, setConfirming] = useState(false);
  const [receipt, setReceipt] = useState<SchedulePublication>();
  const action = useApiAction(access);
  const load = useCallback((signal: AbortSignal) => requestSchedule(access.accessToken, id, signal), [access.accessToken, id]);
  const { state, previousData, refresh } = useApiQuery(load, access.onSessionExpired);
  const detail = state.status === "ready" ? state.data : previousData;
  const schedule = useMemo(() => detail ? { ...detail, unassigned: detail.unassigned ?? unassigned } : undefined,
    [detail, unassigned]);

  function approve() {
    void action.run((signal) => approveSchedule(access.accessToken, id, signal), () => {
      access.onToast({ tone: "success", message: "Đã duyệt phiên bản lịch." });
      onUpdated?.();
      refresh();
    }, (error) => scheduleError(error, "Không duyệt được lịch. Hãy thử lại."));
  }

  function publish(recover = false) {
    void action.run((signal) => publishSchedule(access.accessToken, id, signal), (publication) => {
      setReceipt(publication);
      setConfirming(false);
      if (!recover) {
        access.onToast({ tone: "success", message: "Đã chuyển lịch vào hàng đợi gửi đến thiết bị." });
        onUpdated?.();
        refresh();
      }
    }, (error) => scheduleError(error, recover ? "Không tải được lệnh đã gửi." : "Không gửi được lịch. Hãy thử lại."));
  }

  if (state.status === "error") return <section className="operations-panel" aria-label="Chi tiết phiên bản">
    <PanelFeedback message={scheduleError(state.error, "Không tải được chi tiết phiên bản.")} retry={refresh} />
    {receipt && <ScheduleDelivery {...access} commands={receipt.commands} />}
  </section>;
  if (!schedule) return <section className="operations-panel" aria-label="Chi tiết phiên bản">
    <PanelSkeleton label="Đang tải chi tiết phiên bản" lines={5} />
  </section>;
  const canAct = state.status === "ready" && !action.busy;
  const devices = new Set(schedule.entries.map((entry) => entry.deviceId)).size;
  const assessment = assessSchedule(schedule.solverScore, schedule.entries.length);

  return <section className="schedule-detail" aria-labelledby="schedule-detail-heading">
    <div className="operations-panel">
      <header className="operations-panel-header">
        <div className="operations-actions">
          <h2 id="schedule-detail-heading">Phiên bản {schedule.versionNumber}</h2>
          <ScheduleStatus value={schedule.status} />
        </div>
        <div className="operations-actions">
          <button className="media-button" type="button" disabled={!canAct} onClick={refresh}>Tải lại</button>
          {schedule.status === "DRAFT" && <button className="media-button media-button--primary" type="button"
            disabled={!canAct} onClick={approve}>Duyệt lịch</button>}
          {schedule.status === "APPROVED" && <button className="media-button media-button--primary" type="button"
            disabled={!canAct || devices === 0} onClick={() => { action.clearError(); setConfirming(true); }}>
            Gửi lịch đến thiết bị
          </button>}
          {schedule.status === "PUBLISHED" && !receipt && <button className="media-button" type="button"
            disabled={!canAct} onClick={() => publish(true)}>Xem lệnh đã gửi</button>}
        </div>
      </header>
      <dl className="schedule-metadata">
        <div>
          <dt>Đánh giá lịch</dt>
          <dd>
            {assessment.label}
            {assessment.note && <span className="schedule-assessment-note">{assessment.note}</span>}
            {schedule.solverScore && <details className="schedule-score-details">
              <summary>Chi tiết điểm</summary>
              <code>{schedule.solverScore}</code>
            </details>}
          </dd>
        </div>
        <div><dt>Lượt đã xếp lịch</dt><dd>{number.format(schedule.entries.length)}</dd></div>
        <div><dt>Thiết bị có lịch</dt><dd>{number.format(devices)}</dd></div>
        <div><dt>Ngày tạo</dt><dd><ScheduleTime value={schedule.createdAt} /></dd></div>
        {schedule.approvedAt && <div><dt>Đã duyệt lúc</dt><dd><ScheduleTime value={schedule.approvedAt} /></dd></div>}
        {schedule.publishedAt && <div><dt>Phát hành lúc</dt><dd><ScheduleTime value={schedule.publishedAt} /></dd></div>}
      </dl>
      {(action.busy || state.status === "loading") && <p className="operations-inset operations-note" role="status">
        Đang cập nhật phiên bản…
      </p>}
      {devices === 0 && <p className="operations-inset operations-note">Chạy lại Timefold để tạo lịch có lượt phát.</p>}
      {!confirming && action.failure && <p className="operations-inset identity-notice identity-notice--error" role="alert">
        {action.failure.message}
      </p>}
    </div>
    {receipt && <ScheduleDelivery {...access} commands={receipt.commands} />}
    <ScheduleEntries schedule={schedule} {...access} />
    {confirming && <Dialog title="Xác nhận gửi lịch" busy={action.busy}
      onDismiss={() => { setConfirming(false); action.clearError(); }}>
      <div className="schedule-confirm">
        <p>Gửi phiên bản {schedule.versionNumber} đến {number.format(devices)} thiết bị.
          Theo dõi ACK sau khi lịch được đưa vào hàng đợi.</p>
        {action.failure && <p className="identity-notice identity-notice--error" role="alert">{action.failure.message}</p>}
        <div className="operations-actions">
          <button className="media-button" type="button" disabled={action.busy}
            onClick={() => { setConfirming(false); action.clearError(); }}>Hủy</button>
          <button className="media-button media-button--primary" type="button"
            disabled={action.busy} onClick={() => publish()}>Xác nhận gửi</button>
        </div>
      </div>
    </Dialog>}
  </section>;
}
