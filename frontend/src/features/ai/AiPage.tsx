import { useRef, useState } from "react";
import type { KeyboardEvent } from "react";
import type { ActionAccess } from "../../api/useApiAction";
import { AiSchedulingTool } from "./AiSchedulingTool";
import { OperationsSummaryTool } from "./OperationsSummaryTool";
import { ReconciliationTool } from "./ReconciliationTool";
import "../../components/ai-report.css";
import "./ai.css";

const workflows = [
  { id: "scheduling", title: "Lập lịch phát", admin: false },
  { id: "operations", title: "Tóm tắt vận hành", admin: true },
  { id: "reconciliation", title: "Đối soát lượt phát", admin: false },
] as const;
type WorkflowId = (typeof workflows)[number]["id"];

export function AiPage({ isAdmin, ...access }: ActionAccess & { isAdmin: boolean }) {
  const available = workflows.filter((workflow) => !isAdmin || workflow.admin);
  const [selected, setSelected] = useState<WorkflowId>(isAdmin ? "operations" : "scheduling");
  const [visited, setVisited] = useState<WorkflowId[]>([selected]);
  const tabs = useRef<Partial<Record<WorkflowId, HTMLButtonElement | null>>>({});

  function select(id: WorkflowId) {
    setSelected(id);
    setVisited((previous) => previous.includes(id) ? previous : [...previous, id]);
  }

  function navigate(event: KeyboardEvent<HTMLButtonElement>, index: number) {
    let next: number;
    switch (event.key) {
      case "ArrowRight": next = (index + 1) % available.length; break;
      case "ArrowLeft": next = (index - 1 + available.length) % available.length; break;
      case "Home": next = 0; break;
      case "End": next = available.length - 1; break;
      default: return;
    }
    event.preventDefault();
    const { id } = available[next];
    select(id);
    tabs.current[id]?.focus();
  }

  return <div className="ai-page">
    <div className="ai-tabs" role="tablist" aria-label="Tính năng AI">
      {available.map(({ id, title }, index) => <button key={id} type="button" role="tab" id={`ai-tab-${id}`}
        ref={(button) => { tabs.current[id] = button; }} aria-selected={selected === id} aria-controls={`ai-panel-${id}`}
        tabIndex={selected === id ? 0 : -1} onClick={() => select(id)} onKeyDown={(event) => navigate(event, index)}>
        {title}
      </button>)}
    </div>
    {available.map(({ id }) => <div className="ai-tab-panel" key={id} role="tabpanel"
      id={`ai-panel-${id}`} aria-labelledby={`ai-tab-${id}`} hidden={selected !== id}>
      {visited.includes(id) && (id === "scheduling" ? <AiSchedulingTool {...access} />
        : id === "operations" ? <OperationsSummaryTool {...access} isAdmin={isAdmin} />
        : <ReconciliationTool {...access} />)}
    </div>)}
  </div>;
}
