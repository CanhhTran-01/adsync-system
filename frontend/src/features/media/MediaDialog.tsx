import { useEffect, useId, useRef } from "react";
import type { ReactNode } from "react";

export function MediaDialog({ title, onDismiss, children, busy = false }: {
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
    <dialog ref={panel} className="media-dialog" aria-labelledby={titleId}
      onCancel={(event) => {
        event.preventDefault();
        if (!busy) onDismiss();
      }}>
      <header className="media-dialog-header">
        <h2 id={titleId}>{title}</h2>
        <button className="media-button media-button--close" type="button" aria-label="Đóng"
          disabled={busy} onClick={onDismiss}>×</button>
      </header>
      <div className="media-dialog-content">{children}</div>
    </dialog>
  );
}
