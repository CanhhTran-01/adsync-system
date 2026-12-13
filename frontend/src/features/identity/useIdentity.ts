import { useCallback, useEffect, useState } from "react";
import { IdentityRequestError, requestLogin, requestProfile } from "./api";
import type { LoginCredentials, UserProfile } from "./api";
import { clearSession, readSession, saveSession } from "./sessionStorage";
import type { IdentitySession } from "./sessionStorage";

type IdentityState =
  | { status: "signed-out"; notice?: string }
  | { status: "restoring" | "restore-failed"; session: IdentitySession }
  | { status: "signed-in"; session: IdentitySession; profile: UserProfile };

const expiredMessage = "Phiên đăng nhập không còn hiệu lực. Vui lòng đăng nhập lại.";

function initialState(): IdentityState {
  const session = readSession();
  if (!session) return { status: "signed-out" };
  if (session.expiresAt <= Date.now()) return { status: "signed-out", notice: expiredMessage };
  return { status: "restoring", session };
}

export function useIdentity() {
  const [state, setState] = useState<IdentityState>(initialState);
  const [loadingProfile, setLoadingProfile] = useState(false);
  const session = state.status === "signed-out" ? null : state.session;
  const expireSession = useCallback(() => {
    clearSession();
    setState({ status: "signed-out", notice: expiredMessage });
  }, []);

  useEffect(() => {
    if (!session) {
      clearSession();
      return;
    }
    const timeout = window.setTimeout(expireSession, Math.max(0, session.expiresAt - Date.now()));
    return () => window.clearTimeout(timeout);
  }, [session, expireSession]);

  useEffect(() => {
    if (state.status !== "restoring") return;

    // Xác nhận lại token với backend trước khi hiển thị hồ sơ của phiên đã lưu.
    const controller = new AbortController();
    const { session } = state;
    void requestProfile(session.accessToken, controller.signal)
      .then((profile) => {
        setState((current) => current === state ? { status: "signed-in", session, profile } : current);
      })
      .catch((error: unknown) => {
        if (controller.signal.aborted) return;
        const next: IdentityState = error instanceof IdentityRequestError && error.status === 401
          ? { status: "signed-out", notice: expiredMessage }
          : { status: "restore-failed", session };
        setState((current) => current === state ? next : current);
      });
    return () => controller.abort();
  }, [state]);

  async function signIn(credentials: LoginCredentials, remember: boolean): Promise<boolean> {
    // Chỉ lưu phiên sau khi JWT đã lấy được hồ sơ thành công.
    const login = await requestLogin(credentials);
    const session = { accessToken: login.accessToken, expiresAt: Date.now() + login.expiresIn * 1000 };
    setLoadingProfile(true);
    try {
      const profile = await requestProfile(session.accessToken);
      const remembered = remember && saveSession(session);
      setState({ status: "signed-in", session, profile });
      return remembered;
    } finally {
      setLoadingProfile(false);
    }
  }

  function signOut() {
    clearSession();
    setState({ status: "signed-out" });
  }

  function retryRestore() {
    setState((current) => current.status === "restore-failed"
      ? { status: "restoring", session: current.session }
      : current);
  }

  return { state, loadingProfile, signIn, signOut, retryRestore, expireSession };
}
