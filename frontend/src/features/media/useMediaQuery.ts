import { useEffect, useState } from "react";
import { MediaRequestError } from "./api";

type Result<T> = { status: "ready"; data: T } | { status: "error"; error: unknown };
type Load<T> = (signal: AbortSignal) => Promise<T>;

export function useMediaQuery<T>(load: Load<T>, onSessionExpired: () => void, delay = 0) {
  const [attempt, setAttempt] = useState(0);
  const [result, setResult] = useState<{ load: Load<T>; attempt: number; value: Result<T> }>();

  useEffect(() => {
    const controller = new AbortController();
    const timeout = window.setTimeout(() => {
      void load(controller.signal).then((data) => {
        if (!controller.signal.aborted) setResult({ load, attempt, value: { status: "ready", data } });
      }).catch((error: unknown) => {
        if (controller.signal.aborted) return;
        if (error instanceof MediaRequestError && error.status === 401) {
          onSessionExpired();
          return;
        }
        setResult({ load, attempt, value: { status: "error", error } });
      });
    }, delay);

    return () => {
      window.clearTimeout(timeout);
      controller.abort();
    };
  }, [attempt, delay, load, onSessionExpired]);

  return {
    state: result?.load === load && result.attempt === attempt ? result.value : { status: "loading" } as const,
    previousData: result?.value.status === "ready" ? result.value.data : undefined,
    refresh: () => setAttempt((previous) => previous + 1),
  };
}
