export function CampaignSkeleton({ label, kind = "list" }: { label: string; kind?: "list" | "detail" | "field" }) {
  const rows = kind === "field" ? [1] : [1, 2, 3];
  return <div className={`campaign-skeleton campaign-skeleton--${kind}`} role="status" aria-label={label}>
    {rows.map((row) => <div className="campaign-skeleton-row" aria-hidden="true" key={row}>
      <span className="media-skeleton" /><span className="media-skeleton" />
    </div>)}
  </div>;
}

export function CampaignLoadError({ message, onRetry }: { message: string; onRetry: () => void }) {
  return <div className="campaign-feedback" role="alert">
    <p>{message}</p>
    <button type="button" className="media-button" onClick={onRetry}>Thử lại</button>
  </div>;
}
