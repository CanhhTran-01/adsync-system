import { useState } from "react";
import { useApiAction } from "../../api/useApiAction";
import type { ActionAccess } from "../../api/useApiAction";
import { Dialog } from "../../components/Dialog";
import { AiWorkbench } from "./AiWorkbench";
import { AiReportHistory, formatAiReportTime } from "../../components/AiReportHistory";
import { OperationsSummaryReport } from "./OperationsSummaryReport";
import type { SummaryView } from "./OperationsSummaryReport";
import {
  deleteSavedSummary, requestOperationsSummary, requestSavedSummary, requestSummaryHistory, summaryError,
} from "./operationsSummaryApi";
import type { SavedSummary, SummaryEntry, SummaryUpdate } from "./operationsSummaryApi";

export function OperationsSummaryTool({ isAdmin, ...access }: ActionAccess & { isAdmin: boolean }) {
  const [note, setNote] = useState("");
  const [report, setReport] = useState<SummaryView>();
  const [deleting, setDeleting] = useState<SummaryEntry>();
  const [revision, setRevision] = useState(0);
  const stream = useApiAction(access);
  const history = useApiAction(access);
  const remove = useApiAction(access);
  const busy = stream.busy || history.busy || remove.busy;

  function start(note: string) {
    setNote("");
    history.clearError();
    setReport({ note, facts: {}, progress: {}, explanations: {}, saving: false });
    void stream.run((signal) => requestOperationsSummary(access.accessToken, note, signal,
      (update) => setReport((previous) => previous && applyUpdate(previous, update))), (id) => {
        setReport((previous) => previous && { ...previous, id, saving: false });
        setRevision((value) => value + 1);
      }, (error) => summaryError(error, "Không hoàn tất được báo cáo. Hãy thử chạy lại."));
  }

  function openSaved(id: string) {
    history.cancel();
    if (id === report?.id) return;
    void history.run((signal) => requestSavedSummary(access.accessToken, id, signal), (saved) => {
      stream.clearError();
      setReport(savedView(saved));
    }, (error) => summaryError(error, "Không mở được phiên đã lưu. Hãy thử lại."));
  }

  function deleteSaved(entry: SummaryEntry) {
    void remove.run((signal) => deleteSavedSummary(access.accessToken, entry.id, signal), () => {
      setDeleting(undefined);
      setReport((previous) => previous?.id === entry.id ? undefined : previous);
      setRevision((value) => value + 1);
      access.onToast({ tone: "success", message: "Đã xóa phiên." });
    }, (error) => summaryError(error, "Không xóa được phiên đã lưu. Hãy thử lại."));
  }

  function reset() {
    setNote("");
    setReport(undefined);
    stream.clearError();
    history.clearError();
  }

  return <AiWorkbench title="Tóm tắt vận hành" busy={busy} onNew={reset} openingSession={history.busy}
    sessionKey={report?.restored ? report.id : undefined}
    history={(close) => <AiReportHistory {...access} revision={revision} activeId={report?.id} busy={stream.busy || remove.busy}
      loadHistory={requestSummaryHistory} onSelect={(id) => { close(); openSaved(id); }}
      onDelete={(entry) => { history.cancel(); remove.clearError(); setDeleting(entry); }} />}
    composer={<form className="ai-input-row" onSubmit={(event) => { event.preventDefault(); if (!busy) start(note.trim()); }}>
      <textarea rows={1} aria-label="Ghi chú (không bắt buộc)" maxLength={1000} value={note}
        placeholder="Ví dụ: Tập trung vào các lệnh chưa có ACK"
        onChange={(event) => setNote(event.target.value)} />
      <button type="submit" className="media-button media-button--primary" disabled={busy}>Chạy tóm tắt</button>
    </form>}>
    {history.failure && <p role="alert" className="operations-summary-history-error">{history.failure.message}</p>}
    {report && <OperationsSummaryReport view={report}
      busy={stream.busy} failure={stream.failure?.message} retry={() => start(report.note)} />}
    {!report && <p className="operations-note">
      {isAdmin ? "Trạng thái thiết bị toàn hệ thống" : "Trạng thái thiết bị được gán"}, ACK lịch và lượt phát trong 24 giờ qua.
    </p>}
    {deleting && <Dialog title="Xóa phiên tóm tắt" busy={remove.busy} onDismiss={() => setDeleting(undefined)}>
      <div className="operations-summary-form">
        <p>Phiên lúc {formatAiReportTime(deleting.window.to)} sẽ bị xóa khỏi lịch sử.</p>
        {remove.failure && <p role="alert" className="operations-summary-history-error">{remove.failure.message}</p>}
        <div className="operations-actions">
          <button type="button" className="media-button" autoFocus disabled={remove.busy}
            onClick={() => setDeleting(undefined)}>Hủy</button>
          <button type="button" className="media-button media-button--primary" disabled={remove.busy}
            onClick={() => deleteSaved(deleting)}>{remove.busy ? "Đang xóa…" : "Xóa phiên"}</button>
        </div>
      </div>
    </Dialog>}
  </AiWorkbench>;
}

function applyUpdate(view: SummaryView, update: SummaryUpdate): SummaryView {
  switch (update.type) {
    case "period": return { ...view, window: update.window };
    case "step": return { ...view, progress: { ...view.progress, [update.step]: update.status } };
    case "metrics": return { ...view, facts: { ...view.facts, ...update.facts },
      details: { ...view.details, ...update.details } };
    case "saving": return { ...view, saving: true };
    case "token": return { ...view, explanations: {
      ...view.explanations, [update.step]: (view.explanations[update.step] ?? "") + update.text,
    } };
  }
}

function savedView({ id, window, report }: SavedSummary): SummaryView {
  return { id, window, ...report, restored: true, saving: false, progress: {
    DEVICES: "completed", ACKNOWLEDGEMENTS: "completed", PLAYBACK: "completed", SUMMARY: "completed",
  } };
}
