import { useEffect, useId, useLayoutEffect, useRef, useState, useSyncExternalStore } from "react";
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

export function AiWorkbench({ title, composer, history, busy, openingSession, sessionKey, onNew, children }: {
  title: string;
  composer: ReactNode;
  history: (onSelect: () => void) => ReactNode;
  busy: boolean;
  openingSession: boolean;
  sessionKey?: string;
  onNew: () => void;
  children: ReactNode;
}) {
  const titleId = useId();
  const viewport = useRef<HTMLDivElement>(null);
  const transcript = useRef<HTMLDivElement>(null);
  const follow = useRef(true);
  const [showHistory, setShowHistory] = useState(false);
  const desktop = useSyncExternalStore(subscribeToSidebar, showSidebar);
  const newSession = <button className="media-button" type="button" disabled={busy} onClick={onNew}>Phiên mới</button>;

  useEffect(() => {
    const scrollArea = viewport.current;
    const content = transcript.current;
    if (!scrollArea || !content) return;
    function trackScroll() {
      if (!scrollArea) return;
      follow.current = scrollArea.scrollHeight - scrollArea.scrollTop - scrollArea.clientHeight <= 48;
    }
    const observer = new ResizeObserver(() => {
      if (follow.current) scrollArea.scrollTop = scrollArea.scrollHeight;
    });
    observer.observe(content);
    scrollArea.addEventListener("scroll", trackScroll);
    return () => {
      observer.disconnect();
      scrollArea.removeEventListener("scroll", trackScroll);
    };
  }, []);

  useLayoutEffect(() => {
    follow.current = !sessionKey;
    if (viewport.current) viewport.current.scrollTop = 0;
  }, [sessionKey]);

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
      <div className="ai-thread-content">
        <div className="ai-thread-body" ref={viewport} aria-busy={openingSession}>
          <div ref={transcript} inert={openingSession}>
            <div className={sessionKey ? "ai-transcript ai-transcript-enter" : "ai-transcript"}
              key={sessionKey}>{children}</div>
          </div>
        </div>
        {openingSession && <AiSessionSkeleton />}
      </div>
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

function AiSessionSkeleton() {
  return <div className="ai-session-loading" role="status" aria-label="Đang mở phiên đã lưu">
    <div className="ai-session-skeleton" aria-hidden="true">
      {[0, 1, 2].map((row) => <div className="ai-session-skeleton-step" key={row}>
        <span className="media-skeleton" />
        <span className="media-skeleton" />
        <span className="media-skeleton" />
      </div>)}
    </div>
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
