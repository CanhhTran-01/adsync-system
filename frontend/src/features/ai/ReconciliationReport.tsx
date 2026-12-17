import { formatAiReportTime } from "../../components/AiReportHistory";
import { PanelSkeleton } from "../../components/PanelFeedback";
import type { ReportPeriod } from "../reports/reportPeriods";
import { AiReportSteps } from "./AiReportSteps";
import { AiRequest } from "./AiWorkbench";
import { reconciliationSteps } from "./reconciliationApi";
import type { DeviceDifference, ReconciliationFacts, ReconciliationInput, ReconciliationStep } from "./reconciliationApi";

export type ReconciliationView = {
  id?: string;
  window?: ReportPeriod;
  input: ReconciliationInput;
  facts: Partial<ReconciliationFacts>;
  progress: Partial<Record<ReconciliationStep, "started" | "completed">>;
  explanations: Partial<Record<ReconciliationStep, string>>;
  saving: boolean;
};

const number = new Intl.NumberFormat("vi-VN");
const signed = new Intl.NumberFormat("vi-VN", { signDisplay: "exceptZero" });
const titles: Record<ReconciliationStep, string> = {
  TARGET: "Mục tiêu chiến dịch",
  PLANNED: "Lượt dự kiến",
  COMPLETED: "Lượt hoàn tất",
  DIFFERENCES: "Chênh lệch theo thiết bị",
};

export function ReconciliationReport({ view, busy, failure, onRetry }: {
  view: ReconciliationView;
  busy: boolean;
  failure?: string;
  onRetry: () => void;
}) {
  const window = view.window;
  return <div className="operations-summary-report">
    {view.facts.target && <strong className="reconciliation-campaign-name">{view.facts.target.name}</strong>}
    {window ? <p className="operations-summary-period">
      <time dateTime={window.from}>{formatAiReportTime(window.from)}</time> đến trước{" "}
      <time dateTime={window.to}>{formatAiReportTime(window.to)}</time>
    </p> : busy && <PanelSkeleton label="Đang mở báo cáo đối soát" lines={1} />}
    {view.input.note && <AiRequest label="Ghi chú" text={view.input.note} />}
    {window && <AiReportSteps busy={busy} steps={reconciliationSteps.map((step) => ({
      id: step, title: titles[step], status: view.progress[step], explanation: view.explanations[step],
      metric: stepMetric(step, view.facts), details: () => <StepMetrics step={step} facts={view.facts} window={window} />,
    }))} />}
    <div className="operations-summary-result" aria-live="polite">
      {view.saving && busy && <span>Đang lưu kết quả làm việc…</span>}
      {view.id && <span>Đã lưu kết quả làm việc</span>}
      {failure && <div className="operations-actions">
        <p role="alert">{failure}</p><button type="button" className="media-button" onClick={onRetry}>Thử lại</button>
      </div>}
    </div>
  </div>;
}

function stepMetric(step: ReconciliationStep, facts: Partial<ReconciliationFacts>) {
  switch (step) {
    case "TARGET": return facts.target && goal(facts.target.playTarget, "Chưa đặt mục tiêu");
    case "PLANNED": return facts.planned && number.format(facts.planned.planned);
    case "COMPLETED": return facts.actual && number.format(facts.actual.completed);
    case "DIFFERENCES": return facts.devices && `${number.format(facts.devices.length)} thiết bị`;
  }
}

function StepMetrics({ step, facts, window }: { step: ReconciliationStep; facts: Partial<ReconciliationFacts>; window: ReportPeriod }) {
  switch (step) {
    case "TARGET": return facts.target ? <>
      <strong className="reconciliation-campaign-name">{facts.target.name}</strong>
      <Metrics values={[["Mục tiêu cả chiến dịch", goal(facts.target.playTarget, "Chưa đặt mục tiêu")]]} />
    </> : null;
    case "PLANNED": return facts.planned ? <>
      <Metrics values={[["Lượt dự kiến trong kỳ", number.format(facts.planned.planned)],
        ["Thiết bị có lượt đã xếp", number.format(facts.planned.devicesWithPlays)]]} />
      {facts.planned.targetDevicesWithoutFullEvidence > 0 && <p className="operations-note">
        {number.format(facts.planned.targetDevicesWithoutFullEvidence)} thiết bị mục tiêu thiếu ACK cho một phần hoặc cả kỳ.
      </p>}
    </> : null;
    case "COMPLETED": return facts.actual ? <>
      <Metrics values={[["Hoàn tất trong kỳ", number.format(facts.actual.completed)],
        ["Hoàn tất tính vào mục tiêu", number.format(facts.actual.completedTowardTarget)],
        ["Còn thiếu", goal(facts.actual.remaining, "Chưa đặt mục tiêu")]]} />
      <p className="operations-note">Tiến độ mục tiêu tính trong thời gian chiến dịch, đến trước{" "}
        <time dateTime={facts.actual.countedThrough}>{formatAiReportTime(facts.actual.countedThrough)}</time>.
      </p>
      {!facts.actual.completed && <p className="operations-note">Chưa ghi nhận lượt phát hoàn tất trong kỳ.</p>}
    </> : null;
    case "DIFFERENCES": return facts.devices && <Differences rows={facts.devices} periodStart={window.from} />;
  }
}

function goal(value: string | null, empty: string) { return value === null ? empty : number.format(BigInt(value)); }

function Metrics({ values }: { values: [string, string][] }) {
  return <dl className="operations-summary-metrics">{values.map(([name, value]) => <div key={name}>
    <dt>{name}</dt><dd>{value}</dd>
  </div>)}</dl>;
}

function Differences({ rows, periodStart }: { rows: DeviceDifference[]; periodStart: string }) {
  if (!rows.length) return <p className="operations-note">Chưa có thiết bị hoặc dữ liệu phát cho chiến dịch này trong kỳ.</p>;
  return <div className="operations-table-scroll reconciliation-devices" role="region"
    aria-label="Chênh lệch theo thiết bị" tabIndex={0}>
      <table className="operations-table reconciliation-table">
        <thead><tr><th scope="col">Thiết bị</th><th scope="col">Dự kiến</th><th scope="col">Hoàn tất</th>
          <th scope="col" title="Hoàn tất trừ dự kiến">Chênh lệch</th><th scope="col">Bằng chứng ACK</th></tr></thead>
        <tbody>{rows.map((row) => <tr key={row.deviceId}>
          <th scope="row">{row.name}</th><td>{number.format(row.planned)}</td><td>{number.format(row.completed)}</td>
          <td data-negative={row.difference < 0}>{signed.format(row.difference)}</td>
          <td>{row.scheduleEvidenceFrom === null ? "Chưa có ACK" : Date.parse(row.scheduleEvidenceFrom) <= Date.parse(periodStart)
            ? "Có từ đầu kỳ" : <>Từ <time dateTime={row.scheduleEvidenceFrom}>{formatAiReportTime(row.scheduleEvidenceFrom)}</time></>}</td>
        </tr>)}</tbody>
      </table>
  </div>;
}
