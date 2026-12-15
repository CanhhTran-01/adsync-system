import { useEffect, useState } from "react";
import { ApiRequestError } from "./request";

type Result<T> = { status: "ready"; data: T } | { status: "error"; error: unknown };
type Load<T> = (signal: AbortSignal) => Promise<T>;

type Poll<T> = { interval: number; while?: (data: T) => boolean };

export function useApiQuery<T>(load: Load<T>, onSessionExpired: () => void, delay = 0, poll?: Poll<T>) {
  const [attempt, setAttempt] = useState(0);
  const [result, setResult] = useState<{ load: Load<T>; attempt: number; value: Result<T> }>();

  useEffect(() => {
    const controller = new AbortController();
    async function fetchData() {
      try {
        const data = await load(controller.signal);
        if (controller.signal.aborted) return;
        setResult({ load, attempt, value: { status: "ready", data } });
        if (poll && (!poll.while || poll.while(data))) {
          timeout = window.setTimeout(fetchData, poll.interval);
        }
      } catch (error) {
        if (controller.signal.aborted) return;
        if (error instanceof ApiRequestError && error.status === 401) {
          onSessionExpired();
          return;
        }
        setResult({ load, attempt, value: { status: "error", error } });
      }
    }
    let timeout = window.setTimeout(fetchData, delay);

    return () => {
      window.clearTimeout(timeout);
      controller.abort();
    };
  }, [attempt, delay, load, onSessionExpired, poll]);

  return {
    state: result?.load === load && result.attempt === attempt ? result.value : { status: "loading" } as const,
    previousData: result?.value.status === "ready" ? result.value.data : undefined,
    refresh: () => setAttempt((previous) => previous + 1),
  };
}
