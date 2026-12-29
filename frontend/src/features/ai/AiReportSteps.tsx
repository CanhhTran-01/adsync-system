import { useEffect, useState } from "react";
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

export function AiReportSteps({ steps, busy, after }: {
  steps: ReportStep[];
  busy: boolean;
  after?: ReactNode;
}) {
  // Backend gửi các bước theo thứ tự. Hiển thị lời bình ngay khi từng phần đến qua SSE.
  const active = steps.filter((step) => step.status);
  return <>
    <ol className="ai-step-list" aria-label="Các bước xử lý">
      {active.map((step) => <AiReportStep key={step.id} step={step} busy={busy} />)}
    </ol>
    {active.every((step) => step.status === "completed") && after}
  </>;
}

function AiReportStep({ step, busy }: { step: ReportStep; busy: boolean }) {
  const [open, setOpen] = useState(false);
  const completed = step.status === "completed";
  const processing = !completed && busy;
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
    {step.explanation && <p className="ai-step-commentary ai-full-text">{step.explanation}</p>}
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
    const timer = window.setTimeout(() => setElapsed(true), 2000);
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
