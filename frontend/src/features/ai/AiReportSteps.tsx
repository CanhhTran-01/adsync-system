import { useState } from "react";
import type { ReactNode } from "react";
import { Dialog } from "../../components/Dialog";
import { PanelSkeleton } from "../../components/PanelFeedback";

type ReportStep = {
  id: string;
  title: string;
  status?: "started" | "completed";
  metric?: string;
  explanation?: string;
  details: () => ReactNode;
};

export function AiReportSteps({ steps, busy }: { steps: ReportStep[]; busy: boolean }) {
  const [selected, setSelected] = useState<string>();
  const current = steps.find((step) => step.id === selected);

  return <>
    <ol className="ai-step-grid" aria-label="Các bước xử lý">
      {steps.map(({ id, title, status, metric }) => <li key={id} data-status={status ?? "pending"}>
        <button className="ai-step" type="button" disabled={!status} aria-haspopup="dialog"
          onClick={() => setSelected(id)}>
          <strong>{title}</strong>
          <span>{metric ?? (status === "completed" ? "Đã có dữ liệu" : status ? busy ? "Đang xử lý…" : "Chưa hoàn tất" : "Chờ xử lý")}</span>
          {status && <span className="ai-step-icon" aria-hidden="true">↗</span>}
        </button>
      </li>)}
    </ol>
    {current && <Dialog title={current.title} wide onDismiss={() => setSelected(undefined)}>
      <div className="ai-result-details">
        {current.details()}
        {current.explanation && <p className="ai-full-text">{current.explanation}</p>}
        {busy && !current.explanation && <PanelSkeleton label="Đang tải giải thích" lines={2} />}
        {!busy && !current.explanation && <p className="operations-note">Chưa có giải thích cho bước này.</p>}
      </div>
    </Dialog>}
  </>;
}
