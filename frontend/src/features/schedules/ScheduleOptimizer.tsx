import { useCallback, useState } from "react";
import type { FormEvent } from "react";
import { useApiAction } from "../../api/useApiAction";
import type { ActionAccess } from "../../api/useApiAction";
import { useApiQuery } from "../../api/useApiQuery";
import { Dialog } from "../../components/Dialog";
import { PanelFeedback, PanelSkeleton } from "../../components/PanelFeedback";
import { campaignErrorMessage, requestCampaigns } from "../campaigns/api";
import { PlaylistPager } from "../playlists/PlaylistPager";
import { optimizeSchedule, scheduleError } from "./api";
import type { ScheduleDetail } from "./api";
import { parseScheduleForm } from "./scheduleForm";
import type { ScheduleErrors } from "./scheduleForm";

const emptyWindow = { startAt: "", endAt: "" };
const date = new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "short" });

export function ScheduleOptimizer({ onDismiss, onCreated, ...access }: ActionAccess & {
  onDismiss: () => void;
  onCreated: (draft: ScheduleDetail) => void;
}) {
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState<Map<string, string>>(() => new Map());
  const [window, setWindow] = useState(emptyWindow);
  const [errors, setErrors] = useState<ScheduleErrors>({});
  const action = useApiAction(access);
  const load = useCallback((signal: AbortSignal) => requestCampaigns(access.accessToken, page, signal),
    [access.accessToken, page]);
  const { state, previousData, refresh } = useApiQuery(load, access.onSessionExpired);
  const ready = state.status === "ready" ? state.data : undefined;
  const pager = ready ?? (state.status === "loading" ? previousData : undefined);

  function toggle(id: string, name: string) {
    setSelected((current) => {
      const next = new Map(current);
      if (!next.delete(id)) next.set(id, name);
      return next;
    });
    setErrors((current) => ({ ...current, campaignIds: undefined }));
    action.clearError();
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const parsed = parseScheduleForm([...selected.keys()], window);
    if (parsed.errors) {
      setErrors(parsed.errors);
      return;
    }
    setErrors({});
    void action.run((signal) => optimizeSchedule(access.accessToken, parsed.input, signal), onCreated,
      (error) => scheduleError(error, "Không tạo được lịch. Hãy thử chạy lại Timefold."));
  }

  return <Dialog title="Tạo bản nháp bằng Timefold" busy={action.busy} onDismiss={onDismiss}>
    <form className="schedule-optimize" noValidate onSubmit={submit}>
      <fieldset className="schedule-campaigns" disabled={action.busy}
        aria-describedby={errors.campaignIds ? "schedule-campaign-error" : undefined}>
        <legend>Chiến dịch <small role="status">Đã chọn {selected.size}</small></legend>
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
              onChange={() => toggle(campaign.campaignId, campaign.name)} />
            <span><strong>{campaign.name}</strong>
              <small>{date.format(new Date(campaign.startAt))} – {date.format(new Date(campaign.endAt))}</small></span>
          </label>)}
        </div>}
        {pager && <PlaylistPager page={pager} label="Phân trang chiến dịch để lập lịch"
          disabled={!ready} onPage={setPage} />}
        {selected.size > 0 && <details className="schedule-selected">
          <summary>Xem chiến dịch đã chọn</summary>
          <ul>
            {Array.from(selected, ([id, name]) => <li key={id}>
              <span>{name}</span>
              <button className="media-button" type="button" aria-label={`Bỏ chọn ${name}`}
                onClick={() => toggle(id, name)}>Bỏ chọn</button>
            </li>)}
          </ul>
        </details>}
        {errors.campaignIds && <p id="schedule-campaign-error" className="identity-field-error" role="alert">
          {errors.campaignIds}</p>}
      </fieldset>
      <div className="schedule-window">
        {(["startAt", "endAt"] as const).map((field) => <div className="identity-field" key={field}>
          <label htmlFor={`schedule-${field}`}>{field === "startAt" ? "Bắt đầu" : "Kết thúc"}</label>
          <input type="datetime-local" required id={`schedule-${field}`} value={window[field]}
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
      <p className="operations-note">Nhập thời gian theo múi giờ của trình duyệt.</p>
      {action.failure && <p className="identity-notice identity-notice--error" role="alert">{action.failure.message}</p>}
      <div className="operations-actions">
        <button className="media-button" type="button" disabled={action.busy} onClick={onDismiss}>Hủy</button>
        <button className="media-button media-button--primary" type="submit" disabled={action.busy}>
          {action.busy ? "Đang chạy Timefold…" : "Chạy Timefold"}
        </button>
      </div>
    </form>
  </Dialog>;
}
