import { useEffect, useRef, useState } from "react";
import { ApiRequestError } from "../../api/request";
import type { ToastMessage } from "../../components/Toast";
import { playlistErrorMessage } from "./api";
import type { PlaylistOperation } from "./api";

export type PlaylistAccess = {
  accessToken: string;
  onSessionExpired: () => void;
  onToast: (toast: ToastMessage) => void;
};

export function usePlaylistAction(onSessionExpired: () => void, onToast: PlaylistAccess["onToast"]) {
  const request = useRef<AbortController | null>(null);
  const [busy, setBusy] = useState<PlaylistOperation | null>(null);
  const [failure, setFailure] = useState<{ message: string; code?: string } | null>(null);

  useEffect(() => () => request.current?.abort(), []);

  async function run<T>(
    operation: PlaylistOperation,
    submit: (signal: AbortSignal) => Promise<T>,
    onSuccess: (result: T) => void,
  ) {
    if (request.current) return;
    const controller = new AbortController();
    request.current = controller;
    setFailure(null);
    setBusy(operation);

    try {
      const result = await submit(controller.signal);
      if (!controller.signal.aborted) onSuccess(result);
    } catch (error) {
      if (controller.signal.aborted) return;
      const apiError = error instanceof ApiRequestError ? error : null;
      if (apiError?.status === 401) {
        onSessionExpired();
        return;
      }
      const message = playlistErrorMessage(error, operation);
      setFailure({ message, code: apiError?.code });
      onToast({ tone: "error", message });
    } finally {
      request.current = null;
      if (!controller.signal.aborted) setBusy(null);
    }
  }

  return { busy, failure, clearFailure: () => setFailure(null), run };
}
