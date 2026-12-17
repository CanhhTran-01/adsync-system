import { useId, useState, useSyncExternalStore } from "react";
import type { ReactNode } from "react";
import { Dialog } from "../../components/Dialog";

const sidebarQuery = "(min-width: 850px)";

function subscribeToSidebar(onChange: () => void) {
  const query = window.matchMedia(sidebarQuery);
  query.addEventListener("change", onChange);
  return () => query.removeEventListener("change", onChange);
}

function showSidebar() {
  return window.matchMedia(sidebarQuery).matches;
}

export function AiWorkbench({ title, composer, history, busy, onNew, children }: {
  title: string;
  composer: ReactNode;
  history: (onSelect: () => void) => ReactNode;
  busy: boolean;
  onNew: () => void;
  children: ReactNode;
}) {
  const titleId = useId();
  const [showHistory, setShowHistory] = useState(false);
  const desktop = useSyncExternalStore(subscribeToSidebar, showSidebar);
  const newSession = <button className="media-button" type="button" disabled={busy} onClick={onNew}>Phiên mới</button>;

  return <div className="ai-workbench">
    <section className="operations-panel ai-thread" aria-labelledby={titleId}>
      <header className="operations-panel-header">
        <h2 id={titleId}>{title}</h2>
        {!desktop && <div className="operations-actions">
          {newSession}
          <button className="media-button" type="button" aria-haspopup="dialog"
            onClick={() => setShowHistory(true)}>Lịch sử</button>
        </div>}
      </header>
      <div className="ai-thread-body">{children}</div>
      <footer className="ai-composer">{composer}</footer>
    </section>
    {desktop ? <aside className="operations-panel ai-sessions" aria-label="Lịch sử phiên">
      <header className="operations-panel-header"><h2>Lịch sử phiên</h2>{newSession}</header>
      <div className="ai-sessions-body" tabIndex={0} role="region" aria-label="Danh sách phiên">{history(() => {})}</div>
    </aside> : showHistory && <Dialog title="Lịch sử phiên" onDismiss={() => setShowHistory(false)}>
      {history(() => setShowHistory(false))}
    </Dialog>}
  </div>;
}

export function AiRequest({ text, label }: { text: string; label: string }) {
  const [open, setOpen] = useState(false);
  return <>
    <button className="ai-request" type="button" aria-haspopup="dialog" onClick={() => setOpen(true)}>
      <strong>{label}</strong><span>{text}</span>
    </button>
    {open && <Dialog title={label} onDismiss={() => setOpen(false)}><p className="ai-full-text">{text}</p></Dialog>}
  </>;
}
