import { useEffect, useRef, useState } from "react";
import { ApiRequestError } from "../../api/request";
import type { ToastMessage } from "../../components/Toast";
import { deviceErrorMessage } from "./api";

export type DeviceAccess = {
  accessToken: string;
  onSessionExpired: () => void;
  onToast: (message: ToastMessage) => void;
};

export function useDeviceAction({ onSessionExpired, onToast }: DeviceAccess) {
  const request = useRef<AbortController | null>(null);
  const [busy, setBusy] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string>();
  useEffect(() => () => request.current?.abort(), []);

  async function run<T>(submit: (signal: AbortSignal) => Promise<T>,
    onSuccess: (result: T) => void, fallback: string) {
    if (request.current) return;
    const controller = new AbortController();
    request.current = controller;
    setBusy(true);
    setErrorMessage(undefined);
    try {
      const result = await submit(controller.signal);
      if (!controller.signal.aborted) onSuccess(result);
    } catch (error) {
      if (controller.signal.aborted) return;
      if (error instanceof ApiRequestError && error.status === 401) {
        onSessionExpired();
        return;
      }
      const message = deviceErrorMessage(error, fallback);
      setErrorMessage(message);
      onToast({ tone: "error", message });
    } finally {
      request.current = null;
      if (!controller.signal.aborted) setBusy(false);
    }
  }

  return { busy, errorMessage, run, clearError: () => setErrorMessage(undefined) };
}
