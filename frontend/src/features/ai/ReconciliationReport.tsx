import { formatAiReportTime } from "../../components/AiReportHistory";
import { PanelSkeleton } from "../../components/PanelFeedback";
import type { ReportPeriod } from "../reports/reportPeriods";
import { AiReportSteps, AiSaveStatus } from "./AiReportSteps";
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
  restored?: boolean;
  saving: boolean;
};

const number = new Intl.NumberFormat("vi-VN");
const signed = new Intl.NumberFormat("vi-VN", { signDisplay: "exceptZero" });
const labels = {
  TARGET: { title: "Mục tiêu chiến dịch", started: "Đang lấy mục tiêu chiến dịch…", completed: "Đã lấy mục tiêu chiến dịch" },
  PLANNED: { title: "Lượt dự kiến", started: "Đang đếm lượt đã xếp lịch…", completed: "Đã đếm lượt đã xếp lịch" },
  COMPLETED: { title: "Lượt hoàn tất", started: "Đang đếm lượt phát hoàn tất…", completed: "Đã đếm lượt phát hoàn tất" },
  DIFFERENCES: { title: "Chênh lệch theo thiết bị", started: "Đang tính chênh lệch theo thiết bị…",
    completed: "Đã tính chênh lệch theo thiết bị" },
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
    {window && <AiReportSteps busy={busy} restored={view.restored ? reconciliationSteps.length : 0}
      after={<AiSaveStatus saved={Boolean(view.id)} saving={view.saving && busy} restored={view.restored} />}
      steps={reconciliationSteps.map((step) => {
      const metric = stepMetric(step, view.facts);
      return { id: step, ...labels[step], status: view.progress[step], explanation: view.explanations[step],
        metric, details: metric ? () => <StepMetrics step={step} facts={view.facts} window={window} /> : undefined };
    })} />}
    <div className="operations-summary-result" aria-live="polite">
      {failure && <div className="operations-actions">
        <p role="alert">{failure}</p><button type="button" className="media-button" onClick={onRetry}>Thử lại</button>
      </div>}
    </div>
  </div>;
}

function stepMetric(step: ReconciliationStep, facts: Partial<ReconciliationFacts>) {
  switch (step) {
    case "TARGET": return facts.target && goal(facts.target.playTarget, "Chưa đặt mục tiêu");
    case "PLANNED": return facts.planned && `${number.format(facts.planned.planned)} lượt dự kiến`;
    case "COMPLETED": return facts.actual && `${number.format(facts.actual.completed)} lượt hoàn tất`;
    case "DIFFERENCES": return facts.devices && `${number.format(facts.devices.length)} thiết bị`;
  }
}

function StepMetrics({ step, facts, window }: { step: ReconciliationStep; facts: Partial<ReconciliationFacts>; window: ReportPeriod }) {
  switch (step) {
    case "TARGET": return facts.target ? <>
      <strong className="reconciliation-campaign-name">{facts.target.name}</strong>
      <Metrics values={[["Mục tiêu cả chiến dịch", goal(facts.target.playTarget, "Chưa đặt mục tiêu")],
        ["Bắt đầu", formatAiReportTime(facts.target.startAt)], ["Kết thúc", formatAiReportTime(facts.target.endAt)]]} />
    </> : null;
    case "PLANNED": return facts.planned ? <>
      <Metrics values={[["Lượt dự kiến trong kỳ", number.format(facts.planned.planned)],
        ["Thiết bị có lượt đã xếp", number.format(facts.planned.devicesWithPlays)]]} />
      {facts.planned.targetDevicesWithoutFullEvidence > 0 && <p className="operations-note">
        {number.format(facts.planned.targetDevicesWithoutFullEvidence)} thiết bị mục tiêu thiếu ACK cho một phần hoặc cả kỳ.
      </p>}
      <DevicePlayCounts rows={facts.devices} field="planned" label="Lượt dự kiến" />
    </> : null;
    case "COMPLETED": return facts.actual ? <>
      <Metrics values={[["Hoàn tất trong kỳ", number.format(facts.actual.completed)],
        ["Hoàn tất tính vào mục tiêu", number.format(facts.actual.completedTowardTarget)],
        ["Còn thiếu", goal(facts.actual.remaining, "Chưa đặt mục tiêu")]]} />
      <p className="operations-note">Tiến độ mục tiêu tính trong thời gian chiến dịch, đến trước{" "}
        <time dateTime={facts.actual.countedThrough}>{formatAiReportTime(facts.actual.countedThrough)}</time>.
      </p>
      {!facts.actual.completed && <p className="operations-note">Chưa ghi nhận lượt phát hoàn tất trong kỳ.</p>}
      <DevicePlayCounts rows={facts.devices} field="completed" label="Lượt hoàn tất" />
    </> : null;
    case "DIFFERENCES": return facts.devices && <Differences rows={facts.devices} periodStart={window.from} />;
  }
}

function DevicePlayCounts({ rows, field, label }: {
  rows?: DeviceDifference[];
  field: "planned" | "completed";
  label: string;
}) {
  if (!rows) return <p className="operations-note">Danh sách thiết bị đang được đối chiếu.</p>;
  if (!rows.length) return null;
  return <div className="operations-table-scroll ai-detail-table" role="region" aria-label={label} tabIndex={0}>
    <table className="operations-table">
      <thead><tr><th scope="col">Thiết bị</th><th scope="col">{label}</th></tr></thead>
      <tbody>{rows.map((row) => <tr key={row.deviceId}>
        <th scope="row">{row.name}</th><td>{number.format(row[field])}</td>
      </tr>)}</tbody>
    </table>
  </div>;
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
