import { useEffect, useRef, useState } from "react";
import type { ReactNode } from "react";
import { AccountSkeleton, AccountView } from "./AccountView";
import type { LoginCredentials } from "./api";
import { SignInForm } from "./SignInForm";
import { useIdentity } from "./useIdentity";
import "./identity.css";

type Toast = { tone: "success" | "error"; message: string };

export function IdentityApp() {
  const identity = useIdentity();
  const [toast, setToast] = useState<Toast | null>(null);

  useEffect(() => {
    if (!toast) return;
    const timeout = window.setTimeout(() => setToast(null), 1000);
    return () => window.clearTimeout(timeout);
  }, [toast]);

  async function signIn(credentials: LoginCredentials, remember: boolean) {
    const saved = await identity.signIn(credentials, remember);
    setToast(remember && !saved
      ? { tone: "error", message: "Đã đăng nhập. Trình duyệt không lưu được phiên khi tải lại." }
      : { tone: "success", message: "Đăng nhập thành công." });
  }

  function signOut() {
    identity.signOut();
    setToast({ tone: "success", message: "Đã đăng xuất." });
  }

  const showSignInTitle = identity.state.status === "signed-out" && !identity.loadingProfile;
  return (
    <main className="identity-layout">
      <IdentityCard title={showSignInTitle ? "Đăng nhập hệ thống" : "Tài khoản của bạn"}>
        <IdentityContent identity={identity} onSignIn={signIn} onSignOut={signOut}
          onError={(message) => setToast({ tone: "error", message })} />
      </IdentityCard>
      <div className="identity-toast-region" role="status" aria-atomic="true">
        {toast && <div className={`identity-toast identity-toast--${toast.tone}`}>
          <span aria-hidden="true">{toast.tone === "success" ? "✓" : "!"}</span>{toast.message}
        </div>}
      </div>
    </main>
  );
}

function IdentityContent({ identity, onSignIn, onSignOut, onError }: {
  identity: ReturnType<typeof useIdentity>;
  onSignIn: (credentials: LoginCredentials, remember: boolean) => Promise<void>;
  onSignOut: () => void;
  onError: (message: string) => void;
}) {
  switch (identity.state.status) {
    case "signed-out":
      return (
        <>
          <div hidden={identity.loadingProfile}>
            <SignInForm notice={identity.state.notice} onSignIn={onSignIn} onError={onError} />
          </div>
          {identity.loadingProfile && <AccountSkeleton />}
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
          <button className="identity-button identity-button--primary" type="button" onClick={identity.retryRestore}>
            Thử lại
          </button>
          <button className="identity-button identity-button--secondary" type="button" onClick={onSignOut}>
            Đăng xuất
          </button>
        </div>
      );
    case "signed-in":
      return <AccountView profile={identity.state.profile} onSignOut={onSignOut} />;
  }
}

function IdentityCard({ title, children }: { title: string; children: ReactNode }) {
  const heading = useRef<HTMLHeadingElement>(null);
  useEffect(() => heading.current?.focus({ preventScroll: true }), [title]);

  return (
    <section className="identity-card" aria-labelledby="identity-title">
      <header className="identity-header">
        <div className="identity-brand">
          <span className="identity-brand-mark" aria-hidden="true"><span /></span>
          AdSync
        </div>
        <h1 id="identity-title" ref={heading} tabIndex={-1}>{title}</h1>
      </header>
      {children}
    </section>
  );
}
