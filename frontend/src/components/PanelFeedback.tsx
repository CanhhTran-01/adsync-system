export function PanelFeedback({ message, retry }: { message: string; retry?: () => void }) {
  return <div className="panel-feedback">
    <p role={retry ? "alert" : undefined}>{message}</p>
    {retry && <button type="button" className="media-button" onClick={retry}>Thử lại</button>}
  </div>;
}

export function PanelSkeleton({ label, lines = 3 }: { label: string; lines?: number }) {
  return <div className="panel-skeleton" role="status" aria-label={label}>
    {Array.from({ length: lines }, (_, index) => <span key={index} className="media-skeleton" aria-hidden="true" />)}
  </div>;
}
