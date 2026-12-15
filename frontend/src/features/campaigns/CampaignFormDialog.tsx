import { useCallback, useId, useState } from "react";
import type { ChangeEvent, FormEvent, ReactNode } from "react";
import { useApiQuery } from "../../api/useApiQuery";
import { Dialog } from "../../components/Dialog";
import { Toast } from "../../components/Toast";
import { playlistErrorMessage, requestPlaylists } from "../playlists/api";
import { PlaylistPager } from "../playlists/PlaylistPager";
import { createCampaign, updateCampaign } from "./api";
import type { Campaign } from "./api";
import { CampaignLoadError, CampaignSkeleton } from "./CampaignFeedback";
import { campaignChanges, campaignFormErrors, campaignValues, initialCampaignForm } from "./campaignForm";
import type { CampaignErrors, CampaignField } from "./campaignForm";
import { useCampaignAction } from "./useCampaignAction";
import type { CampaignAccess } from "./useCampaignAction";

export function CampaignFormDialog({ campaign, playlistName, access, onDismiss, onSaved }: {
  campaign?: Campaign;
  playlistName?: string;
  access: CampaignAccess;
  onDismiss: () => void;
  onSaved: (campaign: Campaign) => void;
}) {
  const { accessToken, onSessionExpired } = access;
  const [initial] = useState(() => initialCampaignForm(campaign));
  const [form, setForm] = useState(initial);
  const [selectedName, setSelectedName] = useState(playlistName ?? campaign?.playlistId ?? "");
  const [errors, setErrors] = useState<CampaignErrors>({});
  const [page, setPage] = useState(0);
  const fieldPrefix = useId();
  const action = useCampaignAction(onSessionExpired);
  const load = useCallback((signal: AbortSignal) => requestPlaylists(accessToken, page, signal), [accessToken, page]);
  const playlists = useApiQuery(load, onSessionExpired);
  const result = playlists.state.status === "ready" ? playlists.state.data : undefined;
  const options = result?.items ?? [];
  const serverErrors: CampaignErrors = {
    playlistId: action.failure?.code === "PLAYLIST_NOT_FOUND" ? action.failure.message : undefined,
    endAt: action.failure?.code === "INVALID_CAMPAIGN_WINDOW" ? action.failure.message : undefined,
  };

  function onChange(field: CampaignField, event: ChangeEvent<HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement>) {
    const value = event.currentTarget.value;
    setForm((previous) => ({ ...previous, [field]: value }));
    setErrors((previous) => ({ ...previous, [field]: undefined, ...(field === "startAt" ? { endAt: undefined } : {}) }));
    action.clearError();
    if (field === "playlistId") setSelectedName(options.find((item) => item.playlistId === value)?.name ?? "");
  }

  function fieldProps(field: CampaignField) {
    const id = `${fieldPrefix}-${field}`;
    const error = errors[field] ?? serverErrors[field];
    return {
      id, value: form[field], disabled: action.busy, "aria-invalid": error ? true : undefined,
      "aria-describedby": error ? `${id}-error` : undefined,
      onChange: (event: ChangeEvent<HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement>) => onChange(field, event),
    };
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const invalid = campaignFormErrors(form, campaign);
    setErrors(invalid);
    const first = Object.keys(invalid)[0];
    if (first) {
      action.showError("Kiểm tra các trường được đánh dấu rồi thử lại.");
      document.getElementById(`${fieldPrefix}-${first}`)?.focus();
      return;
    }
    void action.run(
      (signal) => campaign
        ? updateCampaign(accessToken, campaign.campaignId, campaignChanges(form, initial), signal)
        : createCampaign(accessToken, campaignValues(form), signal),
      onSaved, campaign ? "Không lưu được bản nháp. Hãy thử lại." : "Không tạo được chiến dịch. Hãy thử lại.",
    );
  }

  function field(field: CampaignField, label: string, control: ReactNode) {
    const id = `${fieldPrefix}-${field}`;
    const error = errors[field] ?? serverErrors[field];
    return <div className="media-field">
      <label htmlFor={id}>{label}</label>
      {control}
      {error && <p className="media-inline-error" id={`${id}-error`} role="alert">{error}</p>}
    </div>;
  }

  return <Dialog title={campaign ? "Sửa bản nháp" : "Tạo chiến dịch"} onDismiss={onDismiss} busy={action.busy}>
    <form className="campaign-form" onSubmit={submit} noValidate>
      {field("name", "Tên chiến dịch", <input {...fieldProps("name")} required maxLength={255} autoFocus />)}
      {field("playlistId", "Playlist", <select {...fieldProps("playlistId")} required>
        <option value="">Chọn playlist</option>
        {form.playlistId && !options.some((item) => item.playlistId === form.playlistId)
          && <option value={form.playlistId}>{selectedName || form.playlistId}</option>}
        {options.map((item) => <option key={item.playlistId} value={item.playlistId}>{item.name}</option>)}
      </select>)}
      {playlists.state.status === "loading" && <CampaignSkeleton kind="field" label="Đang tải playlist" />}
      {playlists.state.status === "error" && <CampaignLoadError message={playlistErrorMessage(playlists.state.error, "list")}
        onRetry={playlists.refresh} />}
      {result && result.totalElements === 0 && <p className="campaign-muted">Quản trị viên cần tạo playlist trước khi bạn tạo chiến dịch.</p>}
      {result && <PlaylistPager page={result} disabled={action.busy} label="Phân trang playlist để chọn"
        onPage={setPage} />}
      <div className="campaign-form-pair">
        {field("startAt", "Bắt đầu", <input {...fieldProps("startAt")} type="datetime-local" step={1} required />)}
        {field("endAt", "Kết thúc", <input {...fieldProps("endAt")} type="datetime-local" step={1} required />)}
      </div>
      <p className="campaign-muted campaign-time-note">Giờ địa phương của thiết bị này.</p>
      <div className="campaign-form-pair">
        {field("priority", "Mức ưu tiên", <input {...fieldProps("priority")} type="number" step={1} required />)}
        {field("targetPlayCount", "Lượt phát mục tiêu", <input {...fieldProps("targetPlayCount")} inputMode="numeric" maxLength={19} />)}
      </div>
      {field("description", "Mô tả", <textarea {...fieldProps("description")} rows={3} />)}
      {action.failure && !Object.values(errors).some(Boolean) && !Object.values(serverErrors).some(Boolean)
        && <p role="alert" className="media-inline-error">{action.failure.message}</p>}
      <footer className="media-dialog-actions">
        <button type="button" className="media-button" disabled={action.busy} onClick={onDismiss}>Hủy</button>
        <button type="submit" className="media-button media-button--primary" disabled={action.busy || (!campaign && result?.totalElements === 0)}>
          {action.busy ? "Đang lưu…" : campaign ? "Lưu thay đổi" : "Tạo chiến dịch"}
        </button>
      </footer>
    </form>
    <Toast value={action.toast} onDismiss={action.dismissToast} />
  </Dialog>;
}
