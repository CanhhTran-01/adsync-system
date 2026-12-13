import { useEffect, useRef, useSyncExternalStore } from "react";
import { AccountView } from "../features/identity/AccountView";
import type { UserProfile } from "../features/identity/api";
import { MediaLibrary } from "../features/media/MediaLibrary";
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
  return window.location.hash === "#tai-khoan" ? "account" : "media";
}

export function Workspace({ profile, accessToken, onSignOut, onSessionExpired, onToast }: WorkspaceProps) {
  const page = useSyncExternalStore(subscribeToNavigation, activePage);
  const title = page === "media" ? "Thư viện media" : "Tài khoản của bạn";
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
            <a href="#tai-khoan" aria-current={page === "account" ? "page" : undefined}>Tài khoản</a>
          </nav>
          <span className="workspace-role">{profile.role === "ADMIN" ? "Quản trị viên" : "Người dùng"}</span>
        </div>
      </header>
      <main className="workspace-main" aria-labelledby="workspace-title">
        <h1 ref={heading} id="workspace-title" tabIndex={-1}>{title}</h1>
        {page === "media" ? (
          <MediaLibrary accessToken={accessToken} canUpload={profile.role === "ADMIN"}
            onSessionExpired={onSessionExpired} onToast={onToast} />
        ) : (
          <section className="workspace-account" aria-labelledby="workspace-title">
            <AccountView profile={profile} onSignOut={onSignOut} />
          </section>
        )}
      </main>
    </>
  );
}
