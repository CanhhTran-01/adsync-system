import { useCallback, useEffect, useState } from "react";
import type { ReactNode } from "react";
import { Dialog } from "../../components/Dialog";

type ReportStep = {
  id: string;
  title: string;
  started: string;
  completed: string;
  status?: "started" | "completed";
  metric?: string;
  explanation?: string;
  details?: () => ReactNode;
};

const minimumProgressTime = 2000;

export function AiReportSteps({ steps, busy, restored = 0, after }: {
  steps: ReportStep[];
  busy: boolean;
  restored?: number;
  after?: ReactNode;
}) {
  const [shown, setShown] = useState(0);
  const markShown = useCallback((index: number) => setShown((value) => Math.max(value, index + 1)), []);
  const active = steps.filter((step) => step.status);
  const completed = Math.max(shown, restored);
  return <>
    <ol className="ai-step-list" aria-label="Các bước xử lý">
      {active.slice(0, completed + 1).map((step, index) => <AiReportStep key={step.id} step={step}
        index={index} busy={busy} shown={index < completed} onShown={markShown} />)}
    </ol>
    {completed >= active.length && after}
  </>;
}

function AiReportStep({ step, index, busy, shown, onShown }: {
  step: ReportStep;
  index: number;
  busy: boolean;
  shown: boolean;
  onShown: (index: number) => void;
}) {
  const [startedAt] = useState(() => performance.now());
  const [open, setOpen] = useState(false);
  useEffect(() => {
    if (step.status !== "completed" || shown) return;
    const remaining = Math.max(0, minimumProgressTime - (performance.now() - startedAt));
    const timer = window.setTimeout(() => onShown(index), remaining);
    return () => window.clearTimeout(timer);
  }, [step.status, shown, startedAt, index, onShown]);

  const completed = step.status === "completed" && shown;
  const processing = !completed && (busy || step.status === "completed");
  return <li className="ai-step">
    <div className="ai-step-status">
      <span role="status">
        {processing ? <AiProgressIndicator /> : <span className={completed ? "ai-step-check" : "ai-step-stopped"}
          aria-hidden="true">{completed && "✓"}</span>}
        {completed ? step.completed : processing ? step.started : "Bước chưa hoàn tất"}
      </span>
      {completed && step.details && <button type="button" className="ai-step-detail" aria-haspopup="dialog"
        aria-label={`Xem chi tiết ${step.title.toLocaleLowerCase("vi")}`} onClick={() => setOpen(true)}>
        {step.metric ?? "Chi tiết"} <span aria-hidden="true">↗</span>
      </button>}
    </div>
    {completed && step.explanation && <p className="ai-step-commentary ai-full-text">{step.explanation}</p>}
    {open && step.details && <Dialog title={step.title} wide onDismiss={() => setOpen(false)}>
      <div className="ai-result-details">{step.details()}</div>
    </Dialog>}
  </li>;
}

export function AiSaveStatus({ saving, saved, restored = false }: {
  saving: boolean;
  saved: boolean;
  restored?: boolean;
}) {
  return saving || saved ? <AiSaveProgress saved={saved} restored={restored} /> : null;
}

function AiSaveProgress({ saved, restored }: { saved: boolean; restored: boolean }) {
  const [elapsed, setElapsed] = useState(false);
  useEffect(() => {
    if (restored) return;
    const timer = window.setTimeout(() => setElapsed(true), minimumProgressTime);
    return () => window.clearTimeout(timer);
  }, [restored]);

  const complete = saved && (restored || elapsed);
  return <div className="ai-save-status" role="status">
    {complete ? <>
      <span className="ai-step-check" aria-hidden="true">✓</span>
      Hoàn tất lưu kết quả. Bạn có thể xem lại hoặc xóa phiên này trong lịch sử.
    </> : <><AiProgressIndicator /> Đang lưu kết quả làm việc…</>}
  </div>;
}

function AiProgressIndicator() {
  return <span className="ai-progress-bars" aria-hidden="true"><span /><span /><span /><span /></span>;
}
