import { vietnamFormatter } from "../../vietnamTime.ts";
import { useCallback, useState } from "react";
import type { FormEvent } from "react";
import { useApiAction } from "../../api/useApiAction";
import type { ActionAccess } from "../../api/useApiAction";
import { useApiQuery } from "../../api/useApiQuery";
import { Dialog } from "../../components/Dialog";
import { PanelFeedback, PanelSkeleton } from "../../components/PanelFeedback";
import { campaignErrorMessage, requestCampaigns } from "../campaigns/api";
import { localDateTime } from "../campaigns/campaignForm";
import { PlaylistPager } from "../playlists/PlaylistPager";
import type { CampaignMatch, SchedulingPreview } from "./scheduleAiApi";
import { optimizeSchedule, scheduleError } from "./api";
import type { OptimizeRequest, ScheduleDetail } from "./api";
import { parseScheduleForm } from "./scheduleForm";
import type { ScheduleErrors } from "./scheduleForm";

const date = vietnamFormatter({ dateStyle: "short", timeStyle: "short" });

type OptimizerProps = ActionAccess & {
  onDismiss: () => void;
} & (
  | { preview?: never; onConfirm?: never; onCreated: (draft: ScheduleDetail) => void }
  | { preview: SchedulingPreview; onConfirm: (input: OptimizeRequest) => void; onCreated?: never }
);

export function ScheduleOptimizer({ onDismiss, onCreated, onConfirm, preview, ...access }: OptimizerProps) {
  const matches = preview?.campaigns ?? [];
  const initialWindow = {
    startAt: preview?.startAt ? localDateTime(preview.startAt) : "",
    endAt: preview?.endAt ? localDateTime(preview.endAt) : "",
  };
  const [selected, setSelected] = useState(() => new Map(matches.flatMap((match) =>
    match.status === "MATCHED" ? match.candidates.map(({ campaignId, name }) => [campaignId, name] as const) : [])));
  const [window, setWindow] = useState(initialWindow);
  const [showCatalog, setShowCatalog] = useState(false);
  const [showSelected, setShowSelected] = useState(false);
  const [errors, setErrors] = useState<ScheduleErrors>({});
  const action = useApiAction(access);

  function clearCampaignError() {
    setErrors((current) => ({ ...current, campaignIds: undefined }));
    action.clearError();
  }

  function toggle(id: string, name: string) {
    setSelected((current) => {
      const next = new Map(current);
      if (!next.delete(id)) next.set(id, name);
      return next;
    });
    clearCampaignError();
  }

  function chooseCandidate(match: CampaignMatch, id: string) {
    setSelected((current) => {
      const next = new Map(current);
      for (const candidate of match.candidates) {
        next.delete(candidate.campaignId);
        if (candidate.campaignId === id) next.set(id, candidate.name);
      }
      return next;
    });
    clearCampaignError();
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (matches.some((match) => match.status === "AMBIGUOUS"
      && match.candidates.filter((candidate) => selected.has(candidate.campaignId)).length !== 1)) {
      setErrors({ campaignIds: "Chọn một chiến dịch cho từng tên bị trùng." });
      return;
    }
    const parsed = parseScheduleForm([...selected.keys()], {
      startAt: preview?.startAt && window.startAt === initialWindow.startAt ? preview.startAt : window.startAt,
      endAt: preview?.endAt && window.endAt === initialWindow.endAt ? preview.endAt : window.endAt,
    });
    if (parsed.errors) {
      setErrors(parsed.errors);
      return;
    }
    setErrors({});
    if (onConfirm) onConfirm(parsed.input);
    else if (onCreated) void action.run((signal) => optimizeSchedule(access.accessToken, parsed.input, signal), onCreated,
        (error) => scheduleError(error, "Không tạo được lịch. Hãy thử chạy lại Timefold."));
  }

  return <Dialog title={preview ? "Xác nhận lịch bằng AI" : "Tạo bản nháp bằng Timefold"}
    busy={action.busy} onDismiss={onDismiss}>
    <form className={`schedule-optimize${preview ? " schedule-optimize--ai" : ""}`} noValidate onSubmit={submit}>
      <fieldset className="schedule-campaigns" disabled={action.busy}
        aria-describedby={errors.campaignIds ? "schedule-campaign-error" : undefined}>
        <legend>Chọn một hoặc nhiều chiến dịch <small role="status">Đã chọn {selected.size}</small></legend>
        {preview && <div className="schedule-suggestions">
          {matches.filter((match) => match.status === "AMBIGUOUS").map((match) =>
            <label className="identity-field" key={match.requestedName}>
              <span>Chọn chiến dịch cho {match.requestedName}</span>
              <select value={match.candidates.find((candidate) => selected.has(candidate.campaignId))?.campaignId ?? ""}
                aria-invalid={Boolean(errors.campaignIds)} onChange={(event) => chooseCandidate(match, event.currentTarget.value)}>
                <option value="">Chọn một chiến dịch</option>
                {match.candidates.map((candidate) => <option key={candidate.campaignId} value={candidate.campaignId}>
                  {candidate.name} · {date.format(new Date(candidate.startAt))} – {date.format(new Date(candidate.endAt))}
                </option>)}
              </select>
            </label>)}
          {matches.filter((match) => match.status === "NOT_FOUND").map((match) =>
            <p key={match.requestedName} className="operations-note">Không tìm thấy «{match.requestedName}». Chọn chiến dịch trong danh sách.</p>)}
          <button type="button" className="media-button" aria-haspopup="dialog" onClick={() => setShowCatalog(true)}>
            {selected.size ? "Chọn chiến dịch khác" : "Chọn chiến dịch"}
          </button>
        </div>}
        {!preview && <ScheduleCampaignCatalog {...access} selected={selected} onToggle={toggle} />}
        {selected.size > 0 && (preview
          ? <button className="media-button" type="button" aria-haspopup="dialog" onClick={() => setShowSelected(true)}>
            Xem {selected.size} chiến dịch đã chọn
          </button>
          : <details className="schedule-selected">
            <summary>Xem chiến dịch đã chọn</summary>
            <SelectedCampaigns selected={selected} onRemove={toggle} />
          </details>)}
        {errors.campaignIds && <p id="schedule-campaign-error" className="identity-field-error" role="alert">
          {errors.campaignIds}</p>}
      </fieldset>
      <div className="schedule-window">
        {(["startAt", "endAt"] as const).map((field) => <div className="identity-field" key={field}>
          <label htmlFor={`schedule-${field}`}>{field === "startAt" ? "Bắt đầu" : "Kết thúc"}</label>
          <input type="datetime-local" required step={1} id={`schedule-${field}`} value={window[field]}
            disabled={action.busy} aria-invalid={Boolean(errors[field])}
            aria-describedby={errors[field] ? `schedule-${field}-error` : undefined}
            onChange={(event) => {
              setWindow({ ...window, [field]: event.currentTarget.value });
              setErrors({ ...errors, startAt: undefined, endAt: undefined });
              action.clearError();
            }} />
          {errors[field] && <small id={`schedule-${field}-error`} className="identity-field-error" role="alert">
            {errors[field]}</small>}
        </div>)}
      </div>
      <p className="operations-note">Nhập giờ Việt Nam (UTC+7).</p>
      {action.failure && <p className="identity-notice identity-notice--error" role="alert">{action.failure.message}</p>}
      <div className="operations-actions">
        <button className="media-button" type="button" disabled={action.busy} onClick={onDismiss}>Hủy</button>
        <button className="media-button media-button--primary" type="submit" disabled={action.busy}>
          {action.busy ? "Đang chạy Timefold…" : preview ? "Xác nhận và tạo bản nháp" : "Chạy Timefold"}
        </button>
      </div>
    </form>
    {showCatalog && <Dialog title="Chọn chiến dịch" onDismiss={() => setShowCatalog(false)}>
      <div className="schedule-optimize">
        <ScheduleCampaignCatalog {...access} selected={selected} onToggle={toggle} />
        <div className="operations-actions">
          <button type="button" className="media-button media-button--primary" onClick={() => setShowCatalog(false)}>Xong</button>
        </div>
      </div>
    </Dialog>}
    {showSelected && <Dialog title="Chiến dịch đã chọn" onDismiss={() => setShowSelected(false)}>
      {selected.size ? <div className="schedule-selected">
        <SelectedCampaigns selected={selected} onRemove={toggle} />
      </div> : <p className="operations-note">Chưa chọn chiến dịch.</p>}
    </Dialog>}
  </Dialog>;
}

function SelectedCampaigns({ selected, onRemove }: { selected: Map<string, string>; onRemove: (id: string, name: string) => void }) {
  return <ul>
    {Array.from(selected, ([id, name]) => <li key={id}>
      <span>{name}</span>
      <button className="media-button" type="button" aria-label={`Bỏ chọn ${name}`}
        onClick={() => onRemove(id, name)}>Bỏ chọn</button>
    </li>)}
  </ul>;
}

function ScheduleCampaignCatalog({ accessToken, onSessionExpired, selected, onToggle }: ActionAccess & {
  selected: Map<string, string>;
  onToggle: (id: string, name: string) => void;
}) {
  const [page, setPage] = useState(0);
  const load = useCallback((signal: AbortSignal) => requestCampaigns(accessToken, page, signal), [accessToken, page]);
  const { state, previousData, refresh } = useApiQuery(load, onSessionExpired);
  const ready = state.status === "ready" ? state.data : undefined;
  const pager = ready ?? (state.status === "loading" ? previousData : undefined);

  return <>
    {state.status === "loading" && <PanelSkeleton label="Đang tải chiến dịch" />}
    {state.status === "error" && <PanelFeedback
      message={campaignErrorMessage(state.error, "Không tải được danh sách chiến dịch.")} retry={refresh} />}
    {ready?.items.length === 0 && <PanelFeedback message={page > 0
      ? "Trang này không còn chiến dịch." : "Hãy tạo chiến dịch và chọn thiết bị trước khi lập lịch."} />}
    {page > 0 && ready?.items.length === 0 &&
      <button type="button" className="media-button" onClick={() => setPage(0)}>Về trang đầu</button>}
    {ready && <div className="schedule-campaign-options">
      {ready.items.map((campaign) => <label key={campaign.campaignId}>
        <input type="checkbox" checked={selected.has(campaign.campaignId)}
          onChange={() => onToggle(campaign.campaignId, campaign.name)} />
        <span><strong>{campaign.name}</strong>
          <small>{date.format(new Date(campaign.startAt))} – {date.format(new Date(campaign.endAt))}</small></span>
      </label>)}
    </div>}
    {pager && <PlaylistPager page={pager} label="Phân trang chiến dịch để lập lịch"
      disabled={!ready} onPage={setPage} />}
  </>;
}
