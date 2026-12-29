import { vietnamFormatter } from "../vietnamTime.ts";
import { useCallback, useState } from "react";
import type { WorkspaceAccess } from "../api/useApiAction";
import { useApiQuery } from "../api/useApiQuery";
import { PanelFeedback, PanelSkeleton } from "./PanelFeedback";

type Entry = { id: string; window: { to: string }; campaignName?: string };
type Props<T extends Entry> = WorkspaceAccess & {
  revision: number;
  activeId?: string;
  busy: boolean;
  loadHistory: (token: string, page: number, signal: AbortSignal) => Promise<{ items: T[]; hasNext: boolean }>;
  onSelect: (id: string) => void;
  onDelete: (entry: T) => void;
};

const dateTime = vietnamFormatter({
  day: "2-digit", month: "2-digit", year: "numeric", hour: "2-digit", minute: "2-digit", hourCycle: "h23",
});

export function formatAiReportTime(value: string) {
  return dateTime.format(new Date(value));
}

export function AiReportHistory<T extends Entry>(props: Props<T>) {
  return <HistoryList key={props.revision} {...props} />;
}

function HistoryList<T extends Entry>({ accessToken, onSessionExpired, activeId, busy,
  loadHistory, onSelect, onDelete }: Props<T>) {
  const [page, setPage] = useState(0);
  const load = useCallback((signal: AbortSignal) => loadHistory(accessToken, page, signal), [accessToken, page, loadHistory]);
  const { state, refresh } = useApiQuery(load, onSessionExpired);

  return <div className="operations-summary-history">
    {state.status === "loading" && <PanelSkeleton label="Đang tải lịch sử phiên" lines={2} />}
    {state.status === "error" && <PanelFeedback retry={refresh} message="Không tải được lịch sử phiên." />}
    {state.status === "ready" && <>
      {state.data.items.length === 0 ? <PanelFeedback message="Chưa có phiên đã lưu trên trang này." />
        : <ul>{state.data.items.map((entry) => {
          const date = formatAiReportTime(entry.window.to);
          const label = entry.campaignName ? `${entry.campaignName}, ${date}` : date;
          return <li key={entry.id}>
            <button className="media-button" type="button" aria-label={`Mở phiên ${label}`} title={entry.campaignName}
              aria-pressed={entry.id === activeId} disabled={busy} onClick={() => onSelect(entry.id)}>
              <time dateTime={entry.window.to}>{date}</time>
            </button>
            <button className="media-button" type="button" aria-label={`Xóa phiên ${label}`}
              disabled={busy} onClick={() => onDelete(entry)}>Xóa</button>
          </li>;
        })}</ul>}
      {(page > 0 || state.data.hasNext) && <div className="operations-actions operations-summary-history-pager">
        <button type="button" className="media-button" disabled={!page} onClick={() => setPage(page - 1)}>Trang trước</button>
        <button type="button" className="media-button" disabled={!state.data.hasNext} onClick={() => setPage(page + 1)}>Trang sau</button>
      </div>}
    </>}
  </div>;
}
