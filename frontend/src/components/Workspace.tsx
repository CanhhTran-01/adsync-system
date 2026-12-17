import { useEffect, useRef, useSyncExternalStore } from "react";
import { AiPage } from "../features/ai/AiPage";
import { CampaignsPage } from "../features/campaigns/CampaignsPage";
import { DashboardPage } from "../features/dashboard/DashboardPage";
import { AccountView } from "../features/identity/AccountView";
import type { UserProfile } from "../features/identity/api";
import { MediaLibrary } from "../features/media/MediaLibrary";
import { PlaylistLibrary } from "../features/playlists/PlaylistLibrary";
import { DevicesPage } from "../features/devices/DevicesPage";
import { PlaybackLogsPage } from "../features/playback-logs/PlaybackLogsPage";
import { ReportsPage } from "../features/reports/ReportsPage";
import { SchedulesPage } from "../features/schedules/SchedulesPage";
import { Brand } from "./Brand";
import type { ToastMessage } from "./Toast";
import "./workspace.css";

type WorkspaceProps = {
  profile: UserProfile;
  accessToken: string;
  onSignOut: () => void;
  onSessionExpired: () => void;
  onToast: (toast: ToastMessage) => void;
};

function subscribeToNavigation(onChange: () => void) {
  window.addEventListener("hashchange", onChange);
  return () => window.removeEventListener("hashchange", onChange);
}

function activePage() {
  switch (window.location.hash) {
    case "#media": return "media";
    case "#playlist": return "playlists";
    case "#chien-dich": return "campaigns";
    case "#thiet-bi": return "devices";
    case "#lich-phat": return "schedules";
    case "#nhat-ky-phat": return "playbackLogs";
    case "#bao-cao": return "reports";
    case "#ai": return "ai";
    case "#tai-khoan": return "account";
    default: return "dashboard";
  }
}

const pageTitles = {
  dashboard: "Tổng quan",
  media: "Thư viện media", playlists: "Playlist", campaigns: "Chiến dịch", devices: "Thiết bị",
  schedules: "Lịch phát", playbackLogs: "Nhật ký phát", reports: "Báo cáo lượt phát", ai: "AdSync AI", account: "Tài khoản của bạn",
};

const navigation = [
  { page: "dashboard", hash: "#tong-quan", label: "Tổng quan" },
  { page: "media", hash: "#media", label: "Thư viện media" },
  { page: "playlists", hash: "#playlist", label: "Playlist", usersOnly: true },
  { page: "campaigns", hash: "#chien-dich", label: "Chiến dịch", usersOnly: true },
  { page: "schedules", hash: "#lich-phat", label: "Lịch phát", usersOnly: true },
  { page: "devices", hash: "#thiet-bi", label: "Thiết bị" },
  { page: "playbackLogs", hash: "#nhat-ky-phat", label: "Nhật ký phát" },
  { page: "reports", hash: "#bao-cao", label: "Báo cáo" },
  { page: "ai", hash: "#ai", label: "AdSync AI" },
  { page: "account", hash: "#tai-khoan", label: "Tài khoản" },
] as const satisfies ReadonlyArray<{ page: keyof typeof pageTitles; hash: string; label: string; usersOnly?: boolean }>;

export function Workspace({ profile, accessToken, onSignOut, onSessionExpired, onToast }: WorkspaceProps) {
  const active = useSyncExternalStore(subscribeToNavigation, activePage);
  const isAdmin = profile.role === "ADMIN";
  const links = navigation.filter((link) => !isAdmin || !("usersOnly" in link));
  const page = links.some((link) => link.page === active) ? active : "dashboard";
  const heading = useRef<HTMLHeadingElement>(null);
  const aiMain = useRef<HTMLElement>(null);

  useEffect(() => {
    (page === "ai" ? aiMain.current : heading.current)?.focus({ preventScroll: true });
  }, [page]);

  return (
    <>
      <header className="workspace-header">
        <div className="workspace-bar">
          <Brand />
          <nav className="workspace-nav" aria-label="Điều hướng chính">
            {links.map((link) => <a key={link.page} href={link.hash}
              aria-current={page === link.page ? "page" : undefined}>{link.label}</a>)}
          </nav>
          <span className="workspace-role">{isAdmin ? "Quản trị viên" : "Người dùng"}</span>
        </div>
      </header>
      <main className={page === "ai" ? "workspace-main workspace-main--ai" : "workspace-main"}
        ref={page === "ai" ? aiMain : undefined} tabIndex={page === "ai" ? -1 : undefined}
        aria-label={page === "ai" ? pageTitles.ai : undefined} aria-labelledby={page === "ai" ? undefined : "workspace-title"}>
        {page !== "ai" && <h1 ref={heading} id="workspace-title" tabIndex={-1}>{pageTitles[page]}</h1>}
        {page === "dashboard" && <DashboardPage accessToken={accessToken} isAdmin={isAdmin}
          onSessionExpired={onSessionExpired} onToast={onToast} />}
        {page === "media" && <MediaLibrary accessToken={accessToken} canUpload={!isAdmin}
          onSessionExpired={onSessionExpired} onToast={onToast} />}
        {page === "playlists" && <PlaylistLibrary accessToken={accessToken} canEdit={!isAdmin}
          onSessionExpired={onSessionExpired} onToast={onToast} />}
        {page === "campaigns" && <CampaignsPage accessToken={accessToken}
          onSessionExpired={onSessionExpired} onToast={onToast} />}
        {page === "schedules" && <SchedulesPage accessToken={accessToken}
          onSessionExpired={onSessionExpired} onToast={onToast} />}
        {page === "devices" && <DevicesPage accessToken={accessToken} isAdmin={isAdmin}
          onSessionExpired={onSessionExpired} onToast={onToast} />}
        {page === "playbackLogs" && <PlaybackLogsPage accessToken={accessToken} onSessionExpired={onSessionExpired} />}
        {page === "reports" && <ReportsPage accessToken={accessToken} onSessionExpired={onSessionExpired} />}
        {page === "ai" && <AiPage accessToken={accessToken} isAdmin={isAdmin}
          onSessionExpired={onSessionExpired} onToast={onToast} />}
        {page === "account" && (
          <section className="workspace-account" aria-labelledby="workspace-title">
            <AccountView profile={profile} onSignOut={onSignOut} accessToken={accessToken}
              onSessionExpired={onSessionExpired} onToast={onToast} />
          </section>
        )}
      </main>
    </>
  );
}
