import { formatAiReportTime } from "../../components/AiReportHistory";
import type { PreviewStep, SchedulingDraft, SchedulingPreview } from "../schedules/scheduleAiApi";
import { AiReportSteps, AiSaveStatus } from "./AiReportSteps";
import { AiRequest } from "./AiWorkbench";

type Step = { status: "started" | "completed"; text: string };
export type SchedulingView = {
  request: string;
  id?: string;
  preview?: SchedulingPreview;
  draft?: SchedulingDraft;
  steps: Partial<Record<PreviewStep | "draft", Step>>;
  restored?: number;
  openedFromHistory?: boolean;
  saving: boolean;
  saved: boolean;
};

export function AiSchedulingReport({ view, busy, onConfirm, onOpenDraft, onResume }: {
  view: SchedulingView;
  busy: boolean;
  onConfirm: () => void;
  onOpenDraft: () => void;
  onResume?: () => void;
}) {
  const { preview, draft, steps } = view;
  const actions = <>
    {preview && view.id && !draft && !busy && <div className="operations-actions">
      <button className="media-button media-button--primary" type="button" aria-haspopup="dialog" onClick={onConfirm}>
        Xem và xác nhận
      </button>
    </div>}
    {draft && <div className="operations-actions">
      <button className="media-button" type="button" aria-haspopup="dialog" onClick={onOpenDraft}>Mở bản nháp</button>
      {onResume && !busy && !view.saved && <button className="media-button" type="button" onClick={onResume}>
        Tiếp tục giải thích và lưu phiên
      </button>}
    </div>}
    <AiSaveStatus saved={view.saved} saving={view.saving && busy} restored={view.restored === 3} />
  </>;
  return <>
    <AiRequest key={view.request} label="Yêu cầu lập lịch" text={view.request} />
    <AiReportSteps busy={busy} restored={view.restored} after={actions} steps={[
      { id: "campaigns", title: "Chiến dịch", started: "Đang đối chiếu chiến dịch…", completed: "Đã đối chiếu chiến dịch",
        status: steps.campaigns?.status, explanation: steps.campaigns?.text, metric: "Chiến dịch",
        details: preview ? () => <CampaignMatches preview={preview} /> : undefined },
      { id: "window", title: "Khung giờ đề xuất", started: "Đang kiểm tra khung giờ…", completed: "Đã kiểm tra khung giờ",
        status: steps.window?.status, explanation: steps.window?.text, metric: "Khung giờ",
        details: preview ? () => <ScheduleWindow startAt={preview.startAt} endAt={preview.endAt} /> : undefined },
      { id: "draft", title: "Kết quả Timefold", started: "Đang tạo bản nháp bằng Timefold…", completed: "Đã tạo bản nháp Timefold",
        status: steps.draft?.status, explanation: steps.draft?.text, metric: draft && `Phiên bản ${draft.versionNumber}`,
        details: draft ? () => <DraftMetrics draft={draft} /> : undefined },
    ]} />
  </>;
}

function CampaignMatches({ preview }: { preview: SchedulingPreview }) {
  if (preview.campaigns.length === 0) return <p>Chưa xác định được tên chiến dịch trong yêu cầu.</p>;
  return <dl className="ai-step-data">{preview.campaigns.map((match) => <div key={match.requestedName}>
    <dt>{match.requestedName}</dt>
    <dd>{match.status === "NOT_FOUND" ? "Không tìm thấy trong tài khoản" : <ul>
      {match.candidates.map((campaign) => <li key={campaign.campaignId}>
        {campaign.name} · {formatAiReportTime(campaign.startAt)} đến {formatAiReportTime(campaign.endAt)}
      </li>)}
    </ul>}</dd>
  </div>)}</dl>;
}

function ScheduleWindow({ startAt, endAt }: { startAt: string | null; endAt: string | null }) {
  return <dl className="ai-step-data">
    <div><dt>Bắt đầu</dt><dd>{startAt ? formatAiReportTime(startAt) : "Chưa xác định"}</dd></div>
    <div><dt>Kết thúc</dt><dd>{endAt ? formatAiReportTime(endAt) : "Chưa xác định"}</dd></div>
  </dl>;
}

function DraftMetrics({ draft }: { draft: SchedulingDraft }) {
  return <>
    <dl className="ai-step-data">
      <div><dt>Phiên bản</dt><dd>{draft.versionNumber}</dd></div>
      <div><dt>Lượt đã xếp</dt><dd>{draft.scheduledEntries}</dd></div>
      <div><dt>Lượt chưa xếp</dt><dd>{draft.unassigned.length}</dd></div>
      <div><dt>Điểm Timefold</dt><dd>{draft.solverScore ?? "Chưa có điểm"}</dd></div>
    </dl>
    <ScheduleWindow startAt={draft.confirmation.startAt} endAt={draft.confirmation.endAt} />
  </>;
}
