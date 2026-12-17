import { PanelSkeleton } from "../../components/PanelFeedback";
import { formatAiReportTime } from "../../components/AiReportHistory";
import { AiReportSteps, AiSaveStatus } from "./AiReportSteps";
import { AiRequest } from "./AiWorkbench";
import { OperationsDetailList } from "./OperationsDetailList";
import { summarySteps } from "./operationsSummaryApi";
import type { Details, Facts, SummaryStep, SummaryWindow } from "./operationsSummaryApi";

export type SummaryView = {
  id?: string;
  window?: SummaryWindow;
  note: string;
  facts: Partial<Facts>;
  details?: Partial<Details> | null;
  progress: Partial<Record<SummaryStep, "started" | "completed">>;
  explanations: Partial<Record<SummaryStep, string>>;
  restored?: boolean;
  saving: boolean;
};

const number = new Intl.NumberFormat("vi-VN");
const labels = {
  DEVICES: { title: "Trạng thái thiết bị", started: "Đang kiểm tra trạng thái thiết bị…",
    completed: "Đã kiểm tra trạng thái thiết bị" },
  ACKNOWLEDGEMENTS: { title: "Xác nhận lịch", started: "Đang kiểm tra xác nhận lịch…",
    completed: "Đã kiểm tra xác nhận lịch" },
  PLAYBACK: { title: "Hoạt động phát", started: "Đang tổng hợp lượt phát…", completed: "Đã tổng hợp lượt phát" },
  SUMMARY: { title: "Điểm đáng chú ý", started: "Đang tổng hợp các điểm đáng chú ý…",
    completed: "Đã thu thập dữ liệu để tóm tắt" },
};

export function OperationsSummaryReport({ view, busy, failure, retry }: {
  view: SummaryView;
  busy: boolean;
  failure?: string;
  retry: () => void;
}) {
  return <div className="operations-summary-report">
    {view.window ? <p className="operations-summary-period">
      <time dateTime={view.window.from}>{formatAiReportTime(view.window.from)}</time>
      <span> đến </span>
      <time dateTime={view.window.to}>{formatAiReportTime(view.window.to)}</time>
    </p> : busy && <PanelSkeleton label="Đang mở báo cáo vận hành" lines={1} />}
    {view.note && <AiRequest key={view.note} label="Ghi chú" text={view.note} />}
    {view.window && <AiReportSteps busy={busy} restored={view.restored ? summarySteps.length : 0}
      after={<AiSaveStatus saved={Boolean(view.id)} saving={view.saving && busy} restored={view.restored} />}
      steps={summarySteps.map((step) => {
      const metric = stepMetric(step, view.facts);
      return { id: step, ...labels[step], status: view.progress[step], explanation: view.explanations[step],
        metric, details: metric ? () => <>
          <StepMetrics step={step} facts={view.facts} />
          <OperationsDetailList step={step} facts={view.facts} details={view.details} />
        </> : undefined };
    })} />}
    <div className="operations-summary-result" aria-live="polite">
      {failure && <div className="operations-actions">
        <p role="alert">{failure}</p><button className="media-button" type="button" onClick={retry}>Thử lại</button>
      </div>}
    </div>
  </div>;
}

function stepMetric(step: SummaryStep, facts: Partial<Facts>) {
  switch (step) {
    case "DEVICES": return facts.devices && `${number.format(facts.devices.online)} / ${number.format(facts.devices.total)} trực tuyến`;
    case "ACKNOWLEDGEMENTS": return facts.acknowledgements
      && `${number.format(facts.acknowledgements.acknowledged)} / ${number.format(facts.acknowledgements.total)} đã ACK`;
    case "PLAYBACK": return facts.playback && `${number.format(facts.playback.completed)} lượt hoàn tất`;
    case "SUMMARY": return undefined;
  }
}

function StepMetrics({ step, facts }: { step: SummaryStep; facts: Partial<Facts> }) {
  switch (step) {
    case "DEVICES": {
      const counts = facts.devices;
      if (!counts) return null;
      if (!counts.total) return <p className="operations-note">Chưa có thiết bị trong phạm vi báo cáo.</p>;
      return <Metrics entries={[["Thiết bị", counts.total], ["Trực tuyến", counts.online], ["Ngoại tuyến", counts.offline]]} />;
    }
    case "ACKNOWLEDGEMENTS": {
      const counts = facts.acknowledgements;
      if (!counts) return null;
      if (!counts.total) return <p className="operations-note">Chưa có lệnh gửi lịch trong khoảng này.</p>;
      return <Metrics entries={[["Lệnh gửi lịch", counts.total], ["Đã xác nhận", counts.acknowledged],
        ["Chờ ACK", counts.awaitingAck], ["Thất bại", counts.failed], ["Hết hạn", counts.expired]]} />;
    }
    case "PLAYBACK": {
      const counts = facts.playback;
      if (!counts) return null;
      if (!counts.recorded) return <p className="operations-note">Chưa ghi nhận lượt phát trong khoảng này.</p>;
      return <Metrics entries={[["Lượt ghi nhận", counts.recorded], ["Hoàn tất", counts.completed],
        ["Thiết bị có nhật ký", counts.reportingDevices]]} />;
    }
    case "SUMMARY": return null;
  }
}

function Metrics({ entries }: { entries: [string, number][] }) {
  return <dl className="operations-summary-metrics">{entries.map(([label, value]) => <div key={label}>
    <dt>{label}</dt><dd>{number.format(value)}</dd>
  </div>)}</dl>;
}
