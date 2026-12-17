import { useState } from "react";
import { useApiAction } from "../../api/useApiAction";
import type { ActionAccess } from "../../api/useApiAction";
import { AiReportHistory, formatAiReportTime } from "../../components/AiReportHistory";
import { Dialog } from "../../components/Dialog";
import { PanelFeedback } from "../../components/PanelFeedback";
import { scheduleError } from "../schedules/api";
import type { OptimizeRequest } from "../schedules/api";
import {
  deleteSavedScheduling, requestSavedScheduling, requestSchedulingDraft, requestSchedulingHistory,
  requestSchedulingPreview,
} from "../schedules/scheduleAiApi";
import type { PreviewUpdate, SavedScheduling, SchedulingDraftUpdate, SchedulingEntry } from "../schedules/scheduleAiApi";
import { ScheduleDetailPanel } from "../schedules/ScheduleDetailPanel";
import { ScheduleOptimizer } from "../schedules/ScheduleOptimizer";
import { AiSchedulingReport } from "./AiSchedulingReport";
import type { SchedulingView } from "./AiSchedulingReport";
import { AiWorkbench } from "./AiWorkbench";

export function AiSchedulingTool(access: ActionAccess) {
  const [dialog, setDialog] = useState<"confirm" | "draft">();
  const [text, setText] = useState("");
  const [view, setView] = useState<SchedulingView>();
  const [confirmation, setConfirmation] = useState<OptimizeRequest>();
  const [deleting, setDeleting] = useState<SchedulingEntry>();
  const [revision, setRevision] = useState(0);
  const [runNumber, setRunNumber] = useState(0);
  const analysis = useApiAction(access);
  const drafting = useApiAction(access);
  const history = useApiAction(access);
  const remove = useApiAction(access);
  const working = analysis.busy || drafting.busy;
  const busy = working || history.busy || remove.busy;

  function reset() {
    analysis.clearError();
    drafting.clearError();
    history.clearError();
    setDialog(undefined);
    setView(undefined);
    setConfirmation(undefined);
    setText("");
  }

  function requestPreview(request: string) {
    if (!request || busy) return;
    reset();
    setRunNumber((value) => value + 1);
    setView({ request, saving: false, saved: false, steps: { campaigns: { status: "started", text: "" } } });
    void analysis.run(
      (signal) => requestSchedulingPreview(access.accessToken, request, signal,
        (update) => setView((current) => current && previewUpdate(current, update))),
      (result) => {
        setView((current) => current && { ...current, ...result });
        setRevision((value) => value + 1);
      },
      (error) => scheduleError(error, "Không xem trước được lịch AI. Hãy thử lại."),
    );
  }

  function draft(input?: OptimizeRequest) {
    const id = view?.id;
    if (!id || busy) return;
    setDialog(undefined);
    setConfirmation(input);
    setRunNumber((value) => value + 1);
    setView((current) => current && { ...current, saving: false, saved: false, restored: 2,
      steps: { ...current.steps, draft: { status: "started", text: "" } } });
    void drafting.run(
      (signal) => requestSchedulingDraft(access.accessToken, id, input, signal,
        (update) => setView((current) => current && draftUpdate(current, update))),
      (explanation) => {
        setView((current) => current && { ...current, saving: false, saved: true,
          steps: { ...current.steps, draft: { status: "completed", text: explanation } } });
        setRevision((value) => value + 1);
      },
      (error) => scheduleError(error, "Không hoàn tất được phiên lập lịch. Hãy thử lại."),
    );
  }

  function openSaved(id: string) {
    history.cancel();
    if (id === view?.id) return;
    void history.run((signal) => requestSavedScheduling(access.accessToken, id, signal),
      (saved) => { reset(); setRunNumber((value) => value + 1); setView(savedView(saved)); },
      (error) => scheduleError(error, "Không mở được phiên đã lưu. Hãy thử lại."));
  }

  function deleteSaved(entry: SchedulingEntry) {
    void remove.run((signal) => deleteSavedScheduling(access.accessToken, entry.id, signal), () => {
      setDeleting(undefined);
      if (view?.id === entry.id) reset();
      setRevision((value) => value + 1);
      access.onToast({ tone: "success", message: "Đã xóa phiên." });
    }, (error) => scheduleError(error, "Không xóa được phiên đã lưu. Hãy thử lại."));
  }

  return <AiWorkbench title="Lập lịch bằng tiếng Việt" busy={busy} onNew={reset} openingSession={history.busy}
    sessionKey={view?.openedFromHistory ? view.id : undefined}
    history={(close) => <AiReportHistory {...access} revision={revision} activeId={view?.id} busy={working || remove.busy}
      loadHistory={requestSchedulingHistory} onSelect={(id) => { close(); openSaved(id); }}
      onDelete={(entry) => { history.cancel(); remove.clearError(); setDeleting(entry); }} />}
    composer={<form className="ai-input-row" onSubmit={(event) => { event.preventDefault(); requestPreview(text.trim()); }}>
      <textarea rows={1} aria-label="Yêu cầu lập lịch" placeholder="Ví dụ: Xếp lịch chiến dịch Tết Vui ngày mai từ 8h đến 10h"
        required maxLength={2000} value={text} onChange={(event) => setText(event.currentTarget.value)} />
      <button className="media-button media-button--primary" type="submit" disabled={!text.trim() || busy}>Phân tích</button>
    </form>}>
    {history.failure && <PanelFeedback message={history.failure.message} />}
    {!view && <p className="operations-note">Nhập tên chiến dịch và thời gian phát để bắt đầu.</p>}
    {view && <AiSchedulingReport key={runNumber} view={view} busy={working} onConfirm={() => setDialog("confirm")}
      onOpenDraft={() => setDialog("draft")} onResume={drafting.failure ? undefined : () => draft()} />}
    {view && analysis.failure && <PanelFeedback message={analysis.failure.message} retry={() => requestPreview(view.request)} />}
    {analysis.busy && <div className="operations-actions">
      <button className="media-button" type="button" onClick={analysis.cancel}>Dừng phân tích</button>
    </div>}
    {drafting.failure && <PanelFeedback message={drafting.failure.message} retry={() => draft(confirmation)} />}
    {dialog === "confirm" && view?.preview && <ScheduleOptimizer {...access} preview={view.preview}
      onDismiss={() => setDialog(undefined)} onConfirm={draft} />}
    {dialog === "draft" && view?.draft && <Dialog title="Chi tiết lịch phát" wide onDismiss={() => setDialog(undefined)}>
      <ScheduleDetailPanel {...access} id={view.draft.scheduleVersionId} unassigned={view.draft.unassigned} />
    </Dialog>}
    {deleting && <Dialog title="Xóa phiên lập lịch" busy={remove.busy} onDismiss={() => setDeleting(undefined)}>
      <div className="operations-summary-form">
        <p>Xóa phiên lúc {formatAiReportTime(deleting.window.to)} khỏi lịch sử?</p>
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

function previewUpdate(view: SchedulingView, update: PreviewUpdate): SchedulingView {
  if (update.type === "preview") return { ...view, preview: update.preview };
  const step = view.steps[update.step];
  const next = update.type === "step"
    ? { status: update.status, text: step?.text ?? "" }
    : { status: step?.status ?? "started", text: (step?.text ?? "") + update.text } as const;
  return { ...view, steps: { ...view.steps, [update.step]: next } };
}

function draftUpdate(view: SchedulingView, update: SchedulingDraftUpdate): SchedulingView {
  switch (update.type) {
    case "draft": return { ...view, draft: update.draft };
    case "saving": return { ...view, saving: true };
    case "step": return { ...view, steps: { ...view.steps, draft: { status: update.status, text: "" } } };
    case "token": return { ...view, steps: { ...view.steps,
      draft: { status: "completed", text: (view.steps.draft?.text ?? "") + update.text } } };
  }
}

function savedView(saved: SavedScheduling): SchedulingView {
  return { id: saved.id, request: saved.request, preview: saved.preview, draft: saved.draft ?? undefined,
    saving: false, saved: saved.draftCommentary !== null, openedFromHistory: true, restored: saved.draft ? 3 : 2, steps: {
      campaigns: { status: "completed", text: saved.campaignCommentary },
      window: { status: "completed", text: saved.windowCommentary },
      draft: saved.draft ? { status: "completed", text: saved.draftCommentary ?? "" } : undefined,
    } };
}
