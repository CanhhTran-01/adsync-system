import { useCallback, useEffect, useRef, useState } from "react";
import { ApiRequestError } from "../../api/request";
import type { ToastMessage } from "../../components/Toast";
import { campaignErrorMessage } from "./api";

export type CampaignAccess = {
  accessToken: string;
  onSessionExpired: () => void;
  onToast: (toast: ToastMessage) => void;
};

export function useCampaignAction(onSessionExpired: () => void) {
  const request = useRef<AbortController | null>(null);
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState<{ message: string; code?: string }>();
  const [toast, setToast] = useState<ToastMessage | null>(null);
  const dismissToast = useCallback(() => setToast(null), []);

  useEffect(() => () => request.current?.abort(), []);

  function showError(message: string, code?: string) {
    setFailure({ message, code });
    setToast({ tone: "error", message });
  }

  async function run<T>(submit: (signal: AbortSignal) => Promise<T>, onSaved: (result: T) => void, fallback: string) {
    if (request.current) return;
    const controller = new AbortController();
    request.current = controller;
    setFailure(undefined);
    setBusy(true);

    try {
      const result = await submit(controller.signal);
      if (!controller.signal.aborted) onSaved(result);
    } catch (error) {
      if (controller.signal.aborted) return;
      const apiError = error instanceof ApiRequestError ? error : undefined;
      if (apiError?.status === 401) onSessionExpired();
      else showError(campaignErrorMessage(error, fallback), apiError?.code);
    } finally {
      request.current = null;
      if (!controller.signal.aborted) setBusy(false);
    }
  }

  return { busy, failure, toast, dismissToast, showError, clearError: () => setFailure(undefined), run };
}
