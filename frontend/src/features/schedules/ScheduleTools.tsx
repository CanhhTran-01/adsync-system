import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { ApiRequestError } from "../../api/request";
import { useApiAction } from "../../api/useApiAction";
import type { ActionAccess } from "../../api/useApiAction";
import { Dialog } from "../../components/Dialog";
import { PanelFeedback, PanelSkeleton } from "../../components/PanelFeedback";
import { requestDraftExplanation, requestSchedulingPreview } from "./scheduleAiApi";
import type { PreviewStep, PreviewUpdate, SchedulingPreview } from "./scheduleAiApi";
import { scheduleError } from "./api";
import type { ScheduleDetail } from "./api";
import { ScheduleOptimizer } from "./ScheduleOptimizer";

type Step = { status: "started" | "completed"; text: string };
type Steps = Partial<Record<PreviewStep, Step>>;
const labels = {
  campaigns: ["Đang xác định chiến dịch", "Đã đối chiếu chiến dịch"],
  window: ["Đang kiểm tra khung giờ", "Đã kiểm tra khung giờ"],
} as const;

export function ScheduleTools({ onCreated, ...access }: ActionAccess & {
  onCreated: (draft: ScheduleDetail) => void;
}) {
  const [dialog, setDialog] = useState<"manual" | "request" | "confirm">();
  const [text, setText] = useState("");
  const [steps, setSteps] = useState<Steps>({});
  const [preview, setPreview] = useState<SchedulingPreview>();
  const [draft, setDraft] = useState<Pick<ScheduleDetail, "scheduleVersionId" | "versionNumber">>();
  const [explanation, setExplanation] = useState("");
  const [attempt, setAttempt] = useState(0);
  const action = useApiAction(access);
  const commentary = useApiAction(access);

  function handleUpdate(update: PreviewUpdate) {
    if (update.type === "preview") {
      setPreview(update.preview);
    } else {
      setSteps((current) => {
        const step = current[update.step];
        const next = update.type === "step"
          ? { status: update.status, text: step?.text ?? "" }
          : { status: step?.status ?? "started", text: (step?.text ?? "") + update.text } as const;
        return { ...current, [update.step]: next };
      });
    }
  }

  function requestPreview(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!text.trim() || action.busy) return;
    setDialog(undefined);
    dismissExplanation();
    setPreview(undefined);
    setSteps({ campaigns: { status: "started", text: "" } });
    setAttempt((count) => count + 1);
    void action.run((signal) => requestSchedulingPreview(access.accessToken, text.trim(), signal, handleUpdate),
      setPreview, (error) => scheduleError(error, "Không xem trước được lịch AI. Hãy thử lại."));
  }

  function finishAiDraft(created: ScheduleDetail) {
    action.cancel();
    action.clearError();
    setSteps({});
    setPreview(undefined);
    setDialog(undefined);
    setDraft({ scheduleVersionId: created.scheduleVersionId, versionNumber: created.versionNumber });
    onCreated(created);
    explainDraft(created.scheduleVersionId);
  }

  function explainDraft(draftId: string) {
    setExplanation("");
    void commentary.run((signal) => requestDraftExplanation(access.accessToken, draftId, signal, setExplanation),
      setExplanation, draftExplanationError);
  }

  function dismissExplanation() {
    commentary.cancel();
    setDraft(undefined);
  }

  return <>
    <div className="operations-toolbar">
      <p className="operations-note">Tạo bản nháp, duyệt lịch và theo dõi xác nhận từ thiết bị.</p>
      <div className="operations-actions">
        <button className="media-button" type="button" aria-haspopup="dialog"
          onClick={() => setDialog("manual")}>Tạo lịch bằng Timefold</button>
        <button className="media-button media-button--primary" type="button" aria-haspopup="dialog"
          disabled={action.busy} onClick={() => setDialog("request")}>Lập lịch bằng AI</button>
      </div>
    </div>
    {steps.campaigns && <section className="operations-panel schedule-ai-preview" aria-label="Xem trước lịch AI">
      <ul className="schedule-ai-steps" key={attempt}>
        {(["campaigns", "window"] as const).map((key) => {
          const step = steps[key];
          return step && <ProgressStep key={key} name={key} step={step} busy={action.busy} />;
        })}
      </ul>
      {action.failure && <p className="identity-notice identity-notice--error" role="alert">{action.failure.message}</p>}
      <div className="operations-actions">
        {action.busy && <button className="media-button" type="button" onClick={action.cancel}>Dừng phân tích</button>}
        {preview && <button className="media-button media-button--primary" type="button" aria-haspopup="dialog"
          onClick={() => setDialog("confirm")}>Xem và xác nhận</button>}
      </div>
    </section>}
    {draft && <section className="operations-panel schedule-ai-preview" aria-label="Giải thích bản nháp Timefold">
      <div className="operations-actions schedule-explanation-header">
        <h2>Giải thích bản nháp phiên bản {draft.versionNumber}</h2>
        <button className="media-button" type="button" onClick={dismissExplanation}>Đóng</button>
      </div>
      {commentary.busy && !explanation && <PanelSkeleton label="Đang giải thích bản nháp" lines={2} />}
      {explanation && <p className="schedule-ai-comment" aria-busy={commentary.busy}>{explanation}</p>}
      {commentary.failure && <PanelFeedback message={commentary.failure.message}
        retry={() => explainDraft(draft.scheduleVersionId)} />}
    </section>}
    {dialog === "request" && <Dialog title="Lập lịch bằng AI" onDismiss={() => setDialog(undefined)}>
      <form className="schedule-optimize" onSubmit={requestPreview}>
        <div className="identity-field">
          <label htmlFor="ai-schedule-text">Yêu cầu lập lịch</label>
          <textarea id="ai-schedule-text" rows={4} required maxLength={2000} value={text}
            onChange={(event) => setText(event.currentTarget.value)}
            placeholder="Ví dụ: Xếp lịch chiến dịch Tết Vui ngày mai từ 8h đến 10h" />
        </div>
        <div className="operations-actions">
          <button className="media-button" type="button" onClick={() => setDialog(undefined)}>Hủy</button>
          <button className="media-button media-button--primary" type="submit" disabled={!text.trim()}>Xem trước</button>
        </div>
      </form>
    </Dialog>}
    {dialog === "manual" && <ScheduleOptimizer {...access} onDismiss={() => setDialog(undefined)}
      onCreated={(created) => { setDialog(undefined); dismissExplanation(); onCreated(created); }} />}
    {dialog === "confirm" && preview && <ScheduleOptimizer {...access} preview={preview}
      onDismiss={() => setDialog(undefined)} onCreated={finishAiDraft} />}
  </>;
}

function draftExplanationError(error: unknown) {
  const fallback = "Không tải được lời giải thích cho bản nháp. Hãy thử lại.";
  if (error instanceof ApiRequestError && (error.code === "AI_INVALID_RESPONSE" || error.code === "AI_STREAM_INTERRUPTED")) {
    return fallback;
  }
  return scheduleError(error, fallback);
}

function ProgressStep({ name, step, busy }: { name: PreviewStep; step: Step; busy: boolean }) {
  const [showCompleted, setShowCompleted] = useState(false);
  useEffect(() => {
    if (step.status !== "completed") return;
    const timer = window.setTimeout(() => setShowCompleted(true), 200);
    return () => window.clearTimeout(timer);
  }, [step.status]);

  const current = step.status !== "completed" && !busy ? "Phân tích chưa hoàn tất" : labels[name][0];
  return <li>
    <p role="status" className="schedule-ai-step-label">
      {showCompleted && <span className="schedule-ai-check" aria-hidden="true">✓</span>}
      {showCompleted ? labels[name][1] : current}
    </p>
    {!showCompleted && busy && <PanelSkeleton label="Đang phân tích yêu cầu" lines={1} />}
    {showCompleted && step.text && <p className="schedule-ai-comment">{step.text}</p>}
  </li>;
}
