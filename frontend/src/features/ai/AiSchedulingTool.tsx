import { useState } from "react";
import { ApiRequestError } from "../../api/request";
import { useApiAction } from "../../api/useApiAction";
import type { ActionAccess } from "../../api/useApiAction";
import { Dialog } from "../../components/Dialog";
import { PanelFeedback, PanelSkeleton } from "../../components/PanelFeedback";
import { scheduleError } from "../schedules/api";
import type { ScheduleDetail } from "../schedules/api";
import { requestDraftExplanation, requestSchedulingPreview } from "../schedules/scheduleAiApi";
import type { PreviewStep, PreviewUpdate, SchedulingPreview } from "../schedules/scheduleAiApi";
import { ScheduleDetailPanel } from "../schedules/ScheduleDetailPanel";
import { ScheduleOptimizer } from "../schedules/ScheduleOptimizer";
import { AiReportSteps } from "./AiReportSteps";
import { AiRequest, AiWorkbench } from "./AiWorkbench";

type Step = { status: "started" | "completed"; text: string };
const steps = [
  { id: "campaigns", title: "Đối chiếu chiến dịch" },
  { id: "window", title: "Kiểm tra khung giờ" },
] as const;

export function AiSchedulingTool(access: ActionAccess) {
  const [dialog, setDialog] = useState<"confirm" | "draft" | "explanation">();
  const [text, setText] = useState("");
  const [submitted, setSubmitted] = useState("");
  const [progress, setProgress] = useState<Partial<Record<PreviewStep, Step>>>({});
  const [preview, setPreview] = useState<SchedulingPreview>();
  const [draft, setDraft] = useState<ScheduleDetail>();
  const [explanation, setExplanation] = useState("");
  const analysis = useApiAction(access);
  const commentary = useApiAction(access);

  function reset() {
    commentary.cancel();
    commentary.clearError();
    analysis.clearError();
    setDialog(undefined);
    setDraft(undefined);
    setPreview(undefined);
    setSubmitted("");
    setText("");
    setProgress({});
  }

  function handleUpdate(update: PreviewUpdate) {
    if (update.type === "preview") {
      setPreview(update.preview);
      return;
    }
    setProgress((current) => {
      const step = current[update.step];
      const next = update.type === "step"
        ? { status: update.status, text: step?.text ?? "" }
        : { status: step?.status ?? "started", text: (step?.text ?? "") + update.text } as const;
      return { ...current, [update.step]: next };
    });
  }

  function requestPreview(request: string) {
    if (!request || analysis.busy) return;
    reset();
    setSubmitted(request);
    setProgress({ campaigns: { status: "started", text: "" } });
    void analysis.run((signal) => requestSchedulingPreview(access.accessToken, request, signal, handleUpdate),
      setPreview, (error) => scheduleError(error, "Không xem trước được lịch AI. Hãy thử lại."));
  }

  function explainDraft(draftId: string) {
    setExplanation("");
    void commentary.run((signal) => requestDraftExplanation(access.accessToken, draftId, signal, setExplanation),
      setExplanation, draftExplanationError);
  }

  function finishDraft(created: ScheduleDetail) {
    analysis.cancel();
    analysis.clearError();
    setPreview(undefined);
    setDialog(undefined);
    setDraft(created);
    access.onToast({ tone: "success", message: `Đã tạo bản nháp phiên bản ${created.versionNumber}.` });
    explainDraft(created.scheduleVersionId);
  }

  return <AiWorkbench title={draft ? `Phiên bản ${draft.versionNumber}` : "Lập lịch bằng tiếng Việt"}
    busy={analysis.busy} onNew={reset}
    history={() => <div className="ai-schedule-history">
      <p className="operations-note">Xem các bản nháp đã lưu trong lịch sử phiên bản.</p>
      <a href="#lich-phat">Mở lịch sử phiên bản</a>
    </div>}
    composer={<form className="ai-input-row" onSubmit={(event) => { event.preventDefault(); requestPreview(text.trim()); }}>
      <textarea rows={1} aria-label="Yêu cầu lập lịch" placeholder="Ví dụ: Xếp lịch chiến dịch Tết Vui ngày mai từ 8h đến 10h"
        required maxLength={2000} value={text} onChange={(event) => setText(event.currentTarget.value)} />
      <button className="media-button media-button--primary" type="submit" disabled={!text.trim() || analysis.busy}>
        Phân tích
      </button>
    </form>}>
    {!submitted && <p className="operations-note">Nhập tên chiến dịch và thời gian phát để bắt đầu.</p>}
    {submitted && <>
      <AiRequest key={submitted} label="Yêu cầu lập lịch" text={submitted} />
      <AiReportSteps busy={analysis.busy} steps={steps.map((step) => ({
        ...step, status: progress[step.id]?.status, explanation: progress[step.id]?.text, details: () => null,
      }))} />
      {analysis.failure && <PanelFeedback message={analysis.failure.message} retry={() => requestPreview(submitted)} />}
      <div className="operations-actions">
        {analysis.busy && <button className="media-button" type="button" onClick={analysis.cancel}>Dừng phân tích</button>}
        {preview && <button className="media-button media-button--primary" type="button" aria-haspopup="dialog"
          onClick={() => setDialog("confirm")}>Xem và xác nhận</button>}
      </div>
    </>}
    {draft && <div className="ai-draft">
      <strong>Bản nháp phiên bản {draft.versionNumber}</strong>
      <p className="operations-note">{draft.entries.length} lượt đã xếp lịch</p>
      <div className="operations-actions">
        <button className="media-button media-button--primary" type="button" aria-haspopup="dialog"
          onClick={() => setDialog("draft")}>Mở phiên bản</button>
        <button className="media-button" type="button" aria-haspopup="dialog" onClick={() => setDialog("explanation")}>
          {commentary.busy ? "Đang giải thích…" : "Giải thích bản nháp"}
        </button>
      </div>
    </div>}
    {dialog === "confirm" && preview && <ScheduleOptimizer {...access} preview={preview}
      onDismiss={() => setDialog(undefined)} onCreated={finishDraft} />}
    {dialog === "draft" && draft && <Dialog title="Chi tiết lịch phát" wide onDismiss={() => setDialog(undefined)}>
      <ScheduleDetailPanel {...access} id={draft.scheduleVersionId} unassigned={draft.unassigned} />
    </Dialog>}
    {dialog === "explanation" && draft && <Dialog title="Giải thích bản nháp" onDismiss={() => setDialog(undefined)}>
      {commentary.busy && !explanation && <PanelSkeleton label="Đang giải thích bản nháp" lines={2} />}
      {explanation && <p className="ai-full-text" aria-busy={commentary.busy}>{explanation}</p>}
      {commentary.failure && <PanelFeedback message={commentary.failure.message}
        retry={() => explainDraft(draft.scheduleVersionId)} />}
    </Dialog>}
  </AiWorkbench>;
}

function draftExplanationError(error: unknown) {
  const fallback = "Không tải được lời giải thích cho bản nháp. Hãy thử lại.";
  if (error instanceof ApiRequestError && (error.code === "AI_INVALID_RESPONSE" || error.code === "AI_STREAM_INTERRUPTED")) {
    return fallback;
  }
  return scheduleError(error, fallback);
}
