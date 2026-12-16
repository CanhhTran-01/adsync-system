import { useEffect, useRef, useState } from "react";
import type { ToastMessage } from "../components/Toast";
import { ApiRequestError } from "./request";

export type WorkspaceAccess = {
  accessToken: string;
  onSessionExpired: () => void;
};

export type ActionAccess = WorkspaceAccess & { onToast: (message: ToastMessage) => void };

export function useApiAction({ onSessionExpired, onToast }: ActionAccess) {
  const request = useRef<AbortController | null>(null);
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<{ code?: string; message: string }>();
  useEffect(() => () => request.current?.abort(), []);

  async function run<T>(submit: (signal: AbortSignal) => Promise<T>, onSuccess: (result: T) => void,
    describeError: (error: unknown) => string) {
    if (request.current) return;
    const controller = new AbortController();
    request.current = controller;
    setFailure(undefined);
    setBusy(true);
    try {
      const result = await submit(controller.signal);
      if (!controller.signal.aborted) onSuccess(result);
    } catch (error) {
      if (controller.signal.aborted) return;
      const apiError = error instanceof ApiRequestError ? error : undefined;
      if (apiError?.status === 401) onSessionExpired();
      else {
        const message = describeError(error);
        setFailure({ code: apiError?.code, message });
        onToast({ tone: "error", message });
      }
    } finally {
      if (request.current === controller) {
        request.current = null;
        if (!controller.signal.aborted) setBusy(false);
      }
    }
  }

  function cancel() {
    request.current?.abort();
    request.current = null;
    setBusy(false);
  }

  return { busy, failure, run, cancel, clearError: () => setFailure(undefined) };
}
