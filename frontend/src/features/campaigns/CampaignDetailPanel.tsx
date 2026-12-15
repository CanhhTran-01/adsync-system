import { useCallback, useState } from "react";
import { useApiQuery } from "../../api/useApiQuery";
import { Dialog } from "../../components/Dialog";
import { Toast } from "../../components/Toast";
import { playlistErrorMessage, requestPlaylist } from "../playlists/api";
import { campaignErrorMessage, deleteCampaign, requestCampaign } from "./api";
import type { Campaign, CampaignDetail } from "./api";
import { CampaignDeviceList, CampaignDevicesDialog } from "./CampaignDevices";
import { CampaignLoadError, CampaignSkeleton } from "./CampaignFeedback";
import { CampaignFormDialog } from "./CampaignFormDialog";
import { useCampaignAction } from "./useCampaignAction";
import type { CampaignAccess } from "./useCampaignAction";

const timestamp = new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "short" });
const count = new Intl.NumberFormat("vi-VN");

function CampaignTime({ value }: { value: string }) {
  return <time dateTime={value}>{timestamp.format(new Date(value))}</time>;
}

export function CampaignDetailPanel({ id, access, onChanged, onRemoved }: {
  id: string;
  access: CampaignAccess;
  onChanged: () => void;
  onRemoved: () => void;
}) {
  const { accessToken, onSessionExpired } = access;
  const load = useCallback((signal: AbortSignal) => requestCampaign(accessToken, id, signal), [accessToken, id]);
  const detail = useApiQuery(load, onSessionExpired);
  return <section className="campaign-card campaign-detail" aria-label="Chi tiết chiến dịch">
    {detail.state.status === "loading" && <CampaignSkeleton kind="detail" label="Đang tải chi tiết chiến dịch" />}
    {detail.state.status === "error" && <CampaignLoadError
      message={campaignErrorMessage(detail.state.error, "Không tải được chi tiết chiến dịch.")} onRetry={detail.refresh} />}
    {detail.state.status === "ready" && <CampaignDetailContent detail={detail.state.data} access={access}
      onChanged={() => { detail.refresh(); onChanged(); }} onRemoved={onRemoved} />}
  </section>;
}

function CampaignDetailContent({ detail, access, onChanged, onRemoved }: {
  detail: CampaignDetail;
  access: CampaignAccess;
  onChanged: () => void;
  onRemoved: () => void;
}) {
  const { campaign, deviceIds } = detail;
  const { accessToken, onSessionExpired, onToast } = access;
  const [modal, setModal] = useState<"edit" | "devices" | "delete">();
  const loadPlaylist = useCallback((signal: AbortSignal) => requestPlaylist(accessToken, campaign.playlistId, signal),
    [accessToken, campaign.playlistId]);
  const playlist = useApiQuery(loadPlaylist, onSessionExpired);
  const playlistName = playlist.state.status === "ready" ? playlist.state.data.playlist.name : undefined;

  function saved(message: string) {
    setModal(undefined);
    onToast({ tone: "success", message });
    onChanged();
  }

  return <>
    <header className="campaign-panel-header campaign-detail-header">
      <div className="campaign-title">
        <span className="campaign-badge">Bản nháp</span>
        <h2>{campaign.name}</h2>
      </div>
      <div className="campaign-actions">
        <button className="media-button" type="button" onClick={() => setModal("edit")}>Sửa bản nháp</button>
        <button className="media-button campaign-delete" type="button" onClick={() => setModal("delete")}>Xóa</button>
      </div>
    </header>
    <div className="campaign-detail-content">
      <dl className="campaign-facts">
        <div><dt>Playlist</dt><dd>
          {playlistName}
          {playlist.state.status === "loading" && <CampaignSkeleton kind="field" label="Đang tải tên playlist" />}
          {playlist.state.status === "error" && <CampaignLoadError message={playlistErrorMessage(playlist.state.error, "detail")}
            onRetry={playlist.refresh} />}
        </dd></div>
        <div><dt>Mức ưu tiên</dt><dd>{count.format(campaign.priority)}</dd></div>
        <div><dt>Bắt đầu</dt><dd><CampaignTime value={campaign.startAt} /></dd></div>
        <div><dt>Kết thúc</dt><dd><CampaignTime value={campaign.endAt} /></dd></div>
        <div><dt>Lượt phát mục tiêu</dt><dd>{campaign.targetPlayCount === null ? "Chưa đặt" : count.format(campaign.targetPlayCount)}</dd></div>
        <div><dt>Cập nhật</dt><dd><CampaignTime value={campaign.updatedAt} /></dd></div>
        {campaign.description && <div className="campaign-description"><dt>Mô tả</dt><dd>{campaign.description}</dd></div>}
      </dl>
      <section className="campaign-targets" aria-label="Thiết bị mục tiêu">
        <header className="campaign-target-toolbar">
          <h3>Thiết bị mục tiêu <span>{deviceIds.length}</span></h3>
          <button type="button" className="media-button" onClick={() => setModal("devices")}>Chọn thiết bị</button>
        </header>
        <CampaignDeviceList deviceIds={deviceIds} access={access} />
      </section>
    </div>
    {modal === "edit" && <CampaignFormDialog access={access} campaign={campaign} playlistName={playlistName}
      onDismiss={() => setModal(undefined)} onSaved={() => saved("Đã lưu chiến dịch.")} />}
    {modal === "devices" && <CampaignDevicesDialog access={access} detail={detail}
      onDismiss={() => setModal(undefined)} onSaved={() => saved("Đã lưu thiết bị mục tiêu.")} />}
    {modal === "delete" && <DeleteCampaignDialog access={access} campaign={campaign}
      onDismiss={() => setModal(undefined)} onDeleted={() => { onToast({ tone: "success", message: "Đã xóa chiến dịch." }); onRemoved(); }} />}
  </>;
}

function DeleteCampaignDialog({ campaign, access, onDismiss, onDeleted }: {
  campaign: Campaign;
  access: CampaignAccess;
  onDismiss: () => void;
  onDeleted: () => void;
}) {
  const action = useCampaignAction(access.onSessionExpired);
  return <Dialog title="Xóa bản nháp?" busy={action.busy} onDismiss={onDismiss}>
    <div className="campaign-form">
      <p>Xóa <strong>{campaign.name}</strong> và danh sách thiết bị mục tiêu của chiến dịch?</p>
      {action.failure && <p role="alert" className="media-inline-error">{action.failure.message}</p>}
      <footer className="media-dialog-actions">
        <button type="button" className="media-button" disabled={action.busy} onClick={onDismiss} autoFocus>Hủy</button>
        <button type="button" className="media-button campaign-delete-confirm" disabled={action.busy}
          onClick={() => void action.run((signal) => deleteCampaign(access.accessToken, campaign.campaignId, signal),
            onDeleted, "Không xóa được chiến dịch. Hãy thử lại.")}>
          {action.busy ? "Đang xóa…" : "Xóa chiến dịch"}
        </button>
      </footer>
    </div>
    <Toast value={action.toast} onDismiss={action.dismissToast} />
  </Dialog>;
}
