import { useState } from "react";
import { useApiAction } from "../../api/useApiAction";
import type { ActionAccess } from "../../api/useApiAction";
import { AiReportHistory, formatAiReportTime } from "../../components/AiReportHistory";
import { Dialog } from "../../components/Dialog";
import { AiWorkbench } from "./AiWorkbench";
import { ReconciliationDialog } from "./ReconciliationDialog";
import { ReconciliationReport } from "./ReconciliationReport";
import type { ReconciliationView } from "./ReconciliationReport";
import { deleteReconciliation, reconciliationError, requestReconciliationHistory, requestSavedReconciliation,
  runReconciliation } from "./reconciliationApi";
import type { ReconciliationEntry, ReconciliationInput, ReconciliationUpdate, SavedReconciliation } from "./reconciliationApi";
import "./reconciliation.css";

export function ReconciliationTool(access: ActionAccess) {
  const [open, setOpen] = useState(false);
  const [view, setView] = useState<ReconciliationView>();
  const [deleting, setDeleting] = useState<ReconciliationEntry>();
  const [revision, setRevision] = useState(0);
  const [runNumber, setRunNumber] = useState(0);
  const stream = useApiAction(access);
  const history = useApiAction(access);
  const remove = useApiAction(access);
  const busy = stream.busy || history.busy || remove.busy;

  function run(input: ReconciliationInput) {
    setOpen(false);
    setRunNumber((value) => value + 1);
    history.clearError();
    setView({ input, facts: {}, progress: {}, explanations: {}, saving: false });
    void stream.run((signal) => runReconciliation(access.accessToken, input, signal,
      (update) => setView((previous) => previous && applyUpdate(previous, update))), (id) => {
      setView((previous) => previous && { ...previous, id, saving: false });
      setRevision((value) => value + 1);
    }, (error) => reconciliationError(error, "Không hoàn tất được đối soát. Hãy thử chạy lại."));
  }

  function openSaved(id: string) {
    history.cancel();
    if (id === view?.id) return;
    void history.run((signal) => requestSavedReconciliation(access.accessToken, id, signal), (saved) => {
      stream.clearError();
      setRunNumber((value) => value + 1);
      setView(savedView(saved));
    }, (error) => reconciliationError(error, "Không mở được phiên đã lưu. Hãy thử lại."));
  }

  function deleteSaved(entry: ReconciliationEntry) {
    void remove.run((signal) => deleteReconciliation(access.accessToken, entry.id, signal), () => {
      setDeleting(undefined);
      setView((previous) => previous?.id === entry.id ? undefined : previous);
      setRevision((value) => value + 1);
      access.onToast({ tone: "success", message: "Đã xóa phiên." });
    }, (error) => reconciliationError(error, "Không xóa được phiên đã lưu. Hãy thử lại."));
  }

  function reset() {
    setView(undefined);
    stream.clearError();
    history.clearError();
  }

  return <AiWorkbench title="Đối soát lượt phát" busy={busy} onNew={reset} openingSession={history.busy}
    sessionKey={view?.restored ? view.id : undefined}
    history={(close) => <AiReportHistory {...access} revision={revision} activeId={view?.id} busy={stream.busy || remove.busy}
      loadHistory={requestReconciliationHistory} onSelect={(id) => { close(); openSaved(id); }}
      onDelete={(entry) => { history.cancel(); remove.clearError(); setDeleting(entry); }} />}
    composer={<button type="button" className="media-button media-button--primary" aria-haspopup="dialog"
      disabled={busy} onClick={() => setOpen(true)}>Chọn chiến dịch và kỳ đối soát</button>}>
    {history.failure && <p role="alert" className="operations-summary-history-error">{history.failure.message}</p>}
    {view && <ReconciliationReport key={runNumber} view={view} busy={stream.busy}
      failure={stream.failure?.message} onRetry={() => run(view.input)} />}
    {!view && <p className="operations-note">So sánh lịch có ACK và lượt phát hoàn tất theo từng thiết bị.</p>}
    {open && <ReconciliationDialog {...access} onDismiss={() => setOpen(false)} onRun={run} />}
    {deleting && <Dialog title="Xóa phiên đối soát" busy={remove.busy} onDismiss={() => setDeleting(undefined)}>
      <div className="operations-summary-form">
        <p>Xóa phiên của chiến dịch <strong>{deleting.campaignName}</strong>, kỳ kết thúc lúc {formatAiReportTime(deleting.window.to)}?</p>
        {remove.failure && <p role="alert" className="operations-summary-history-error">{remove.failure.message}</p>}
        <div className="operations-actions">
          <button type="button" className="media-button" autoFocus disabled={remove.busy} onClick={() => setDeleting(undefined)}>Hủy</button>
          <button type="button" className="media-button media-button--primary" disabled={remove.busy}
            onClick={() => deleteSaved(deleting)}>{remove.busy ? "Đang xóa…" : "Xóa phiên"}</button>
        </div>
      </div>
    </Dialog>}
  </AiWorkbench>;
}

function applyUpdate(view: ReconciliationView, update: ReconciliationUpdate): ReconciliationView {
  switch (update.type) {
    case "period": return { ...view, window: update.window };
    case "step": return { ...view, progress: { ...view.progress, [update.step]: update.status } };
    case "metrics": return { ...view, facts: { ...view.facts, ...update.facts } };
    case "saving": return { ...view, saving: true };
    case "token": return { ...view, explanations: {
      ...view.explanations, [update.step]: (view.explanations[update.step] ?? "") + update.text,
    } };
  }
}

function savedView({ id, window, report }: SavedReconciliation): ReconciliationView {
  return { id, window, input: { ...window, campaignId: report.facts.target.campaignId, note: report.note },
    facts: report.facts, explanations: report.explanations, saving: false, restored: true,
    progress: { TARGET: "completed", PLANNED: "completed", COMPLETED: "completed", DIFFERENCES: "completed" } };
}
