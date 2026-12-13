import { useCallback, useEffect, useRef, useState } from "react";
import type { ReactNode } from "react";
import { Brand } from "../../components/Brand";
import { Toast } from "../../components/Toast";
import type { ToastMessage } from "../../components/Toast";
import { Workspace } from "../../components/Workspace";
import { AccountSkeleton } from "./AccountView";
import type { LoginCredentials } from "./api";
import { SignInForm } from "./SignInForm";
import { useIdentity } from "./useIdentity";
import "./identity.css";

export function IdentityApp() {
  const identity = useIdentity();
  const [toast, setToast] = useState<ToastMessage | null>(null);
  const dismissToast = useCallback(() => setToast(null), []);

  async function signIn(credentials: LoginCredentials, remember: boolean) {
    const saved = await identity.signIn(credentials, remember);
    setToast(remember && !saved
      ? { tone: "error", message: "Đã đăng nhập. Trình duyệt không lưu được phiên khi tải lại." }
      : { tone: "success", message: "Đăng nhập thành công." });
  }

  function signOut() {
    identity.signOut();
    window.history.replaceState(null, "", window.location.pathname + window.location.search);
    setToast({ tone: "success", message: "Đã đăng xuất." });
  }

  const showSignInTitle = identity.state.status === "signed-out" && !identity.loadingProfile;
  return (
    <>
      {identity.state.status === "signed-in" ? (
        <Workspace profile={identity.state.profile} accessToken={identity.state.session.accessToken}
          onSignOut={signOut} onSessionExpired={identity.expireSession} onToast={setToast} />
      ) : (
        <main className="identity-layout">
          <IdentityCard title={showSignInTitle ? "Đăng nhập hệ thống" : "Tài khoản của bạn"}>
            <IdentityContent state={identity.state} loadingProfile={identity.loadingProfile}
              retryRestore={identity.retryRestore} onSignIn={signIn} onSignOut={signOut}
              onError={(message) => setToast({ tone: "error", message })} />
          </IdentityCard>
        </main>
      )}
      <Toast value={toast} onDismiss={dismissToast} />
    </>
  );
}

function IdentityContent({ state, loadingProfile, retryRestore, onSignIn, onSignOut, onError }: {
  state: Exclude<ReturnType<typeof useIdentity>["state"], { status: "signed-in" }>;
  loadingProfile: boolean;
  retryRestore: () => void;
  onSignIn: (credentials: LoginCredentials, remember: boolean) => Promise<void>;
  onSignOut: () => void;
  onError: (message: string) => void;
}) {
  switch (state.status) {
    case "signed-out":
      return (
        <>
          <div hidden={loadingProfile}>
            <SignInForm notice={state.notice} onSignIn={onSignIn} onError={onError} />
          </div>
          {loadingProfile && <AccountSkeleton />}
        </>
      );
    case "restoring":
      return <AccountSkeleton />;
    case "restore-failed":
      return (
        <div className="account-view">
          <p className="identity-notice identity-notice--error" role="alert">
            Không thể tải hồ sơ tài khoản. Kiểm tra kết nối với máy chủ rồi thử lại.
          </p>
          <button className="identity-button identity-button--primary" type="button" onClick={retryRestore}>
            Thử lại
          </button>
          <button className="identity-button identity-button--secondary" type="button" onClick={onSignOut}>
            Đăng xuất
          </button>
        </div>
      );
  }
}

function IdentityCard({ title, children }: { title: string; children: ReactNode }) {
  const heading = useRef<HTMLHeadingElement>(null);
  useEffect(() => heading.current?.focus({ preventScroll: true }), [title]);

  return (
    <section className="identity-card" aria-labelledby="identity-title">
      <header className="identity-header">
        <Brand />
        <h1 id="identity-title" ref={heading} tabIndex={-1}>{title}</h1>
      </header>
      {children}
    </section>
  );
}
