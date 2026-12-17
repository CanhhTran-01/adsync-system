import { PanelSkeleton } from "../../components/PanelFeedback";
import { formatAiReportTime } from "../../components/AiReportHistory";
import { AiReportSteps } from "./AiReportSteps";
import { AiRequest } from "./AiWorkbench";
import { summarySteps } from "./operationsSummaryApi";
import type { Facts, SummaryStep, SummaryWindow } from "./operationsSummaryApi";

export type SummaryView = {
  id?: string;
  window?: SummaryWindow;
  note: string;
  facts: Partial<Facts>;
  progress: Partial<Record<SummaryStep, "started" | "completed">>;
  explanations: Partial<Record<SummaryStep, string>>;
  saving: boolean;
};

const number = new Intl.NumberFormat("vi-VN");
const titles: Record<SummaryStep, string> = {
  DEVICES: "Trạng thái thiết bị",
  ACKNOWLEDGEMENTS: "Xác nhận lịch",
  PLAYBACK: "Hoạt động phát",
  SUMMARY: "Điểm đáng chú ý",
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
    {view.window && <AiReportSteps busy={busy} steps={summarySteps.map((step) => ({
      id: step, title: titles[step], status: view.progress[step], explanation: view.explanations[step],
      metric: stepMetric(step, view.facts), details: () => <StepMetrics step={step} facts={view.facts} />,
    }))} />}
    <div className="operations-summary-result" aria-live="polite">
      {view.id && <span>Đã lưu kết quả làm việc</span>}
      {view.saving && busy && <span>Đang lưu kết quả làm việc…</span>}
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
