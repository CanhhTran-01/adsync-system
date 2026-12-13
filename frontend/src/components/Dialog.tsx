import { useEffect, useId, useRef } from "react";
import type { ReactNode } from "react";

import "./dialog.css";

export function Dialog({ title, onDismiss, children, busy = false }: {
  title: string;
  onDismiss: () => void;
  children: ReactNode;
  busy?: boolean;
}) {
  const panel = useRef<HTMLDialogElement>(null);
  const opener = useRef<HTMLElement | null>(null);
  const titleId = useId();

  useEffect(() => {
    const dialog = panel.current;
    if (!dialog) return;
    if (!opener.current && document.activeElement instanceof HTMLElement) opener.current = document.activeElement;
    dialog.showModal();
    return () => {
      dialog.close();
      queueMicrotask(() => {
        if (!dialog.open && opener.current?.isConnected) opener.current.focus({ preventScroll: true });
      });
    };
  }, []);

  return (
    <dialog ref={panel} className="app-dialog" aria-labelledby={titleId}
      onCancel={(event) => {
        event.preventDefault();
        if (!busy) onDismiss();
      }}>
      <header className="app-dialog-header">
        <h2 id={titleId}>{title}</h2>
        <button className="media-button app-dialog-close" type="button" aria-label="Đóng"
          disabled={busy} onClick={onDismiss}>×</button>
      </header>
      <div className="app-dialog-content">{children}</div>
    </dialog>
  );
}
