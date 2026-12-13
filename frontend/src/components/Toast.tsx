import { useEffect } from "react";

export type ToastMessage = { tone: "success" | "error"; message: string };

export function Toast({ value, onDismiss }: {
  value: ToastMessage | null;
  onDismiss: () => void;
}) {
  useEffect(() => {
    if (!value) return;
    const timeout = window.setTimeout(onDismiss, 1000);
    return () => window.clearTimeout(timeout);
  }, [value, onDismiss]);

  return (
    <div className="identity-toast-region" role="status" aria-atomic="true">
      {value && <div className={`identity-toast identity-toast--${value.tone}`}>
        <span aria-hidden="true">{value.tone === "success" ? "✓" : "!"}</span>{value.message}
      </div>}
    </div>
  );
}
