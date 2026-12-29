import { vietnamFormatter } from "../../vietnamTime.ts";
import { useCallback, useRef, useState } from "react";
import { useApiQuery } from "../../api/useApiQuery";
import { PlaylistPager } from "../playlists/PlaylistPager";
import { campaignErrorMessage, requestCampaigns } from "./api";
import type { Campaign } from "./api";
import { CampaignDetailPanel } from "./CampaignDetailPanel";
import { CampaignLoadError, CampaignSkeleton } from "./CampaignFeedback";
import { CampaignFormDialog } from "./CampaignFormDialog";
import type { CampaignAccess } from "./useCampaignAction";
import "./campaigns.css";

const date = vietnamFormatter({ dateStyle: "short" });

export function CampaignsPage(access: CampaignAccess) {
  const { accessToken, onSessionExpired, onToast } = access;
  const [page, setPage] = useState(0);
  const [selected, setSelected] = useState<string>();
  const [creating, setCreating] = useState(false);
  const detail = useRef<HTMLDivElement>(null);
  const load = useCallback((signal: AbortSignal) => requestCampaigns(accessToken, page, signal), [accessToken, page]);
  const library = useApiQuery(load, onSessionExpired);
  const result = library.state.status === "ready" ? library.state.data : undefined;
  const controls = result ?? (library.state.status === "loading" ? library.previousData : undefined);
  const activeId = selected ?? result?.items[0]?.campaignId;

  function changePage(next: number) {
    setSelected(undefined);
    setPage(next);
    library.refresh();
  }

  function select(id: string) {
    setSelected(id);
    if (window.matchMedia("(max-width: 760px)").matches) {
      requestAnimationFrame(() => detail.current?.scrollIntoView({ block: "start" }));
    }
  }

  function created(campaign: Campaign) {
    setCreating(false);
    changePage(0);
    select(campaign.campaignId);
    onToast({ tone: "success", message: "Đã tạo chiến dịch." });
  }

  function removed() {
    const lastItemOnPage = result?.items.length === 1;
    changePage(lastItemOnPage ? Math.max(0, page - 1) : page);
  }

  return <div className="campaign-workspace">
    <section className="campaign-card" aria-label="Danh sách chiến dịch">
      <header className="campaign-panel-header campaign-list-header">
        <span aria-live="polite">{controls ? `${controls.totalElements} chiến dịch` : "Danh sách chiến dịch"}</span>
        <button type="button" className="media-button media-button--primary" onClick={() => setCreating(true)}>Tạo chiến dịch</button>
      </header>
      {library.state.status === "loading" && <CampaignSkeleton label="Đang tải danh sách chiến dịch" />}
      {library.state.status === "error" && <CampaignLoadError
        message={campaignErrorMessage(library.state.error, "Không tải được danh sách chiến dịch.")} onRetry={library.refresh} />}
      {result && (result.items.length > 0 ? <ul className="campaign-list">
        {result.items.map((campaign) => <li key={campaign.campaignId}>
          <button type="button" aria-current={activeId === campaign.campaignId || undefined} onClick={() => select(campaign.campaignId)}>
            <strong>{campaign.name}</strong>
            <span><time dateTime={campaign.startAt}>{date.format(new Date(campaign.startAt))}</time> – <time dateTime={campaign.endAt}>{date.format(new Date(campaign.endAt))}</time></span>
          </button>
        </li>)}
      </ul> : <div className="campaign-empty">
        <p>{page === 0 ? "Bạn chưa có chiến dịch. Tạo một bản nháp để bắt đầu." : "Trang này không còn chiến dịch."}</p>
        {page > 0 && <button type="button" className="media-button" onClick={() => changePage(0)}>Về trang đầu</button>}
      </div>)}
      {controls && <PlaylistPager page={controls} disabled={!result} label="Phân trang chiến dịch" onPage={changePage} />}
    </section>
    {activeId && <div ref={detail} className="campaign-detail-column">
      <CampaignDetailPanel key={activeId} id={activeId} access={access} onChanged={library.refresh} onRemoved={removed} />
    </div>}
    {creating && <CampaignFormDialog access={access} onDismiss={() => setCreating(false)} onSaved={created} />}
  </div>;
}
