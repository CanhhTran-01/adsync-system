import { parseVietnamTime, vietnamFormatter, vietnamInput } from "../../vietnamTime.ts";
import { useCallback, useId, useState } from "react";
import type { FormEvent } from "react";
import type { WorkspaceAccess } from "../../api/useApiAction";
import { useApiQuery } from "../../api/useApiQuery";
import { Dialog } from "../../components/Dialog";
import { PanelFeedback, PanelSkeleton } from "../../components/PanelFeedback";
import { requestCampaigns, campaignErrorMessage } from "../campaigns/api";
import type { Campaign } from "../campaigns/api";
import { PlaylistPager } from "../playlists/PlaylistPager";
import type { ReconciliationInput } from "./reconciliationApi";
import { reportPeriods } from "../reports/reportPeriods";

const date = vietnamFormatter({ dateStyle: "short" });

export function ReconciliationDialog({ accessToken, onSessionExpired, onDismiss, onRun }: WorkspaceAccess & {
  onDismiss: () => void;
  onRun: (input: ReconciliationInput) => void;
}) {
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState<Campaign>();
  const [from, setFrom] = useState(() => localInput(new Date(reportPeriods(new Date(), 7)[0].from)));
  const [to, setTo] = useState(() => localInput(new Date()));
  const [note, setNote] = useState("");
  const [periodError, setPeriodError] = useState(false);
  const formId = useId();
  const load = useCallback((signal: AbortSignal) => requestCampaigns(accessToken, page, signal), [accessToken, page]);
  const list = useApiQuery(load, onSessionExpired);
  const ready = list.state.status === "ready" ? list.state.data : undefined;
  const pager = ready ?? list.previousData;
  const campaigns = ready?.items ?? [];

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const start = parseVietnamTime(from);
    const end = parseVietnamTime(to);
    if (!selected) return;
    if (!(start < end)) { setPeriodError(true); return; }
    onRun({ campaignId: selected.campaignId, from: start.toISOString(), to: end.toISOString(), note: note.trim() });
  }

  return <Dialog title="Chọn chiến dịch và kỳ đối soát" onDismiss={onDismiss}>
    <form className="operations-summary-form reconciliation-form" onSubmit={submit}>
      <label htmlFor={`${formId}-campaign`}>Chiến dịch</label>
      <select id={`${formId}-campaign`} value={selected?.campaignId ?? ""} required
        onChange={(event) => setSelected(campaigns.find((campaign) => campaign.campaignId === event.target.value))}>
        <option value="">Chọn chiến dịch</option>
        {selected && !campaigns.some((item) => item.campaignId === selected.campaignId)
          && <option value={selected.campaignId}>{campaignLabel(selected)}</option>}
        {campaigns.map((campaign) => <option key={campaign.campaignId} value={campaign.campaignId}>
          {campaignLabel(campaign)}
        </option>)}
      </select>
      {list.state.status === "loading" && <PanelSkeleton label="Đang tải chiến dịch" lines={1} />}
      {list.state.status === "error" && <PanelFeedback retry={list.refresh}
        message={campaignErrorMessage(list.state.error, "Không tải được danh sách chiến dịch.")} />}
      {ready && !ready.items.length && <p className="operations-note">Chưa có chiến dịch trên trang này.</p>}
      {pager && <PlaylistPager page={pager}
        label="Phân trang danh sách chiến dịch" disabled={!ready} onPage={setPage} />}
      <p className="operations-note">Giờ Việt Nam (UTC+7).</p>
      <div className="reconciliation-period-inputs">
        <label>Từ thời điểm<input type="datetime-local" value={from} required
          onChange={(event) => { setPeriodError(false); setFrom(event.target.value); }} /></label>
        <label>Đến trước thời điểm<input type="datetime-local" value={to} required aria-invalid={periodError}
          aria-describedby={periodError ? `${formId}-period-error` : undefined}
          onChange={(event) => { setPeriodError(false); setTo(event.target.value); }} /></label>
      </div>
      {periodError && <p className="identity-field-error" role="alert" id={`${formId}-period-error`}>
        Thời điểm kết thúc phải sau thời điểm bắt đầu.
      </p>}
      <label htmlFor={`${formId}-note`}>Ghi chú (không bắt buộc)</label>
      <textarea id={`${formId}-note`} rows={2} maxLength={1000} value={note}
        placeholder="Ví dụ: Tập trung vào thiết bị có chênh lệch lớn" onChange={(event) => setNote(event.target.value)} />
      <div className="operations-actions">
        <button type="button" className="media-button" onClick={onDismiss}>Hủy</button>
        <button type="submit" className="media-button media-button--primary" disabled={!selected}>Chạy đối soát</button>
      </div>
    </form>
  </Dialog>;
}

function localInput(value: Date) {
  return vietnamInput(value).slice(0, 16);
}

function campaignLabel(campaign: Campaign) {
  return `${campaign.name} · ${date.format(new Date(campaign.startAt))} – ${date.format(new Date(campaign.endAt))}`;
}
