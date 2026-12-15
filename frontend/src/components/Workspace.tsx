import { useEffect, useRef, useSyncExternalStore } from "react";
import { CampaignsPage } from "../features/campaigns/CampaignsPage";
import { AccountView } from "../features/identity/AccountView";
import type { UserProfile } from "../features/identity/api";
import { MediaLibrary } from "../features/media/MediaLibrary";
import { PlaylistLibrary } from "../features/playlists/PlaylistLibrary";
import { DevicesPage } from "../features/devices/DevicesPage";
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
    case "#playlist": return "playlists";
    case "#chien-dich": return "campaigns";
    case "#thiet-bi": return "devices";
    case "#tai-khoan": return "account";
    default: return "media";
  }
}

const pageTitles = { media: "Thư viện media", playlists: "Playlist", campaigns: "Chiến dịch", devices: "Thiết bị", account: "Tài khoản của bạn" };

export function Workspace({ profile, accessToken, onSignOut, onSessionExpired, onToast }: WorkspaceProps) {
  const active = useSyncExternalStore(subscribeToNavigation, activePage);
  const isAdmin = profile.role === "ADMIN";
  const page = isAdmin && active === "campaigns" ? "media" : active;
  const heading = useRef<HTMLHeadingElement>(null);

  useEffect(() => {
    heading.current?.focus({ preventScroll: true });
  }, [page]);

  return (
    <>
      <header className="workspace-header">
        <div className="workspace-bar">
          <Brand />
          <nav className="workspace-nav" aria-label="Điều hướng chính">
            <a href="#media" aria-current={page === "media" ? "page" : undefined}>Thư viện media</a>
            <a href="#playlist" aria-current={page === "playlists" ? "page" : undefined}>Playlist</a>
            {!isAdmin && <a href="#chien-dich" aria-current={page === "campaigns" ? "page" : undefined}>Chiến dịch</a>}
            <a href="#thiet-bi" aria-current={page === "devices" ? "page" : undefined}>Thiết bị</a>
            <a href="#tai-khoan" aria-current={page === "account" ? "page" : undefined}>Tài khoản</a>
          </nav>
          <span className="workspace-role">{isAdmin ? "Quản trị viên" : "Người dùng"}</span>
        </div>
      </header>
      <main className="workspace-main" aria-labelledby="workspace-title">
        <h1 ref={heading} id="workspace-title" tabIndex={-1}>{pageTitles[page]}</h1>
        {page === "media" && <MediaLibrary accessToken={accessToken} canUpload={isAdmin}
          onSessionExpired={onSessionExpired} onToast={onToast} />}
        {page === "playlists" && <PlaylistLibrary accessToken={accessToken} canEdit={isAdmin}
          onSessionExpired={onSessionExpired} onToast={onToast} />}
        {page === "campaigns" && <CampaignsPage accessToken={accessToken}
          onSessionExpired={onSessionExpired} onToast={onToast} />}
        {page === "devices" && <DevicesPage accessToken={accessToken} isAdmin={isAdmin}
          onSessionExpired={onSessionExpired} onToast={onToast} />}
        {page === "account" && (
          <section className="workspace-account" aria-labelledby="workspace-title">
            <AccountView profile={profile} onSignOut={onSignOut} />
          </section>
        )}
      </main>
    </>
  );
}
