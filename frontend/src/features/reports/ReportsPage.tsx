import { vietnamFormatter } from "../../vietnamTime.ts";
import { useCallback, useEffect, useRef, useState } from "react";
import { loadInBatches } from "../../api/loadInBatches";
import type { WorkspaceAccess } from "../../api/useApiAction";
import { useApiQuery } from "../../api/useApiQuery";
import { Dialog } from "../../components/Dialog";
import { PanelFeedback, PanelSkeleton } from "../../components/PanelFeedback";
import type { Device } from "../devices/api";
import { playbackLogErrorMessage, requestPlaybackLogs } from "../playback-logs/api";
import { PlaybackDevicePicker } from "../playback-logs/PlaybackDevicePicker";
import { reportPeriods, reportRanges } from "./reportPeriods";
import type { ReportDays, ReportPeriod } from "./reportPeriods";
import "./reports.css";

const shortDate = vietnamFormatter({ day: "2-digit", month: "2-digit" });
const fullDate = vietnamFormatter({ dateStyle: "full" });
const tableDate = vietnamFormatter({ day: "2-digit", month: "2-digit", year: "numeric" });
const number = new Intl.NumberFormat("vi-VN");
type DailyTotal = ReportPeriod & { count: number };

export function ReportsPage({ accessToken, onSessionExpired }: WorkspaceAccess) {
  const [days, setDays] = useState<ReportDays>(7);
  const [device, setDevice] = useState<Device>();
  const [choosingDevice, setChoosingDevice] = useState(false);
  const deviceId = device?.deviceId;
  const load = useCallback((signal: AbortSignal) => loadInBatches(reportPeriods(new Date(), days), signal,
    async (period): Promise<DailyTotal> => {
      const page = await requestPlaybackLogs(accessToken, { page: 0, size: 1, deviceId, ...period }, signal);
      return { ...period, count: page.totalElements };
    }), [accessToken, days, deviceId]);
  const { state, refresh } = useApiQuery(load, onSessionExpired);

  return <div className="reports-page">
    <section className="operations-toolbar" aria-label="Bộ lọc báo cáo">
      <div className="operations-actions" role="group" aria-label="Khoảng thời gian báo cáo">
        {reportRanges.map((range) => <button className="media-button" type="button" key={range.days}
          aria-pressed={range.days === days} onClick={() => setDays(range.days)}>{range.label}</button>)}
      </div>
      <div className="operations-actions">
        <button className="media-button report-device-button" type="button" aria-haspopup="dialog"
          aria-label={`Lọc thiết bị, ${device ? device.name : "tất cả thiết bị"}`}
          onClick={() => setChoosingDevice(true)}>{device ? device.name : "Tất cả thiết bị"}</button>
        <button className="media-button" type="button" disabled={state.status === "loading"} onClick={refresh}>Tải lại</button>
      </div>
    </section>
    <p className="operations-note">Đếm lượt theo thời điểm bắt đầu, theo giờ Việt Nam (UTC+7).</p>
    {state.status === "loading" && <div className="operations-panel">
      <PanelSkeleton label="Đang tải báo cáo lượt phát" lines={5} />
    </div>}
    {state.status === "error" && <div className="operations-panel">
      <PanelFeedback message={playbackLogErrorMessage(state.error)} retry={refresh} />
    </div>}
    {state.status === "ready" && <PlaybackReport key={`${days}/${deviceId ?? ""}`} totals={state.data} />}
    {choosingDevice && <PlaybackDevicePicker accessToken={accessToken} onSessionExpired={onSessionExpired}
      title="Lọc thiết bị trong báo cáo" selectedId={deviceId} onDismiss={() => setChoosingDevice(false)}
      onSelect={(selected) => { setDevice(selected); setChoosingDevice(false); }} />}
  </div>;
}

function PlaybackReport({ totals }: { totals: DailyTotal[] }) {
  const [selected, setSelected] = useState<string>();
  const [showData, setShowData] = useState(false);
  const chart = useRef<HTMLDivElement>(null);
  const current = totals.find((day) => day.from === selected) ?? totals.at(-1);
  const total = totals.reduce((sum, day) => sum + day.count, 0);
  const peak = Math.max(1, ...totals.map((day) => day.count));
  useEffect(() => {
    const viewport = chart.current;
    if (viewport) viewport.scrollLeft = viewport.scrollWidth;
  }, [totals]);

  return <div className="playback-report">
    <div className="operations-panel report-summary">
      <span>Tổng lượt phát</span><strong>{number.format(total)}</strong>
      <a href="#nhat-ky-phat">Mở nhật ký phát</a>
    </div>
    <section className="operations-panel" aria-labelledby="report-chart-heading">
      <header className="operations-panel-header">
        <h2 id="report-chart-heading">Lượt phát theo ngày</h2>
        <div className="report-chart-actions">
          {current && <output className="operations-note" aria-live="polite">
            {fullDate.format(new Date(current.from))} · {number.format(current.count)} lượt
          </output>}
          <button type="button" className="media-button" aria-haspopup="dialog"
            onClick={() => setShowData(true)}>Xem bảng số liệu</button>
        </div>
      </header>
      {total === 0 ? <PanelFeedback message="Chưa ghi nhận lượt phát trong khoảng này." />
        : <div ref={chart} className="report-chart-scroll" tabIndex={0} role="region" aria-label="Biểu đồ lượt phát">
          <div className="report-bars" style={{ gridTemplateColumns: `repeat(${totals.length}, minmax(42px, 1fr))` }}>
            {totals.map((day) => <button key={day.from} type="button" aria-pressed={current?.from === day.from}
              className="report-bar" onClick={() => setSelected(day.from)}
              aria-label={`${fullDate.format(new Date(day.from))}, ${number.format(day.count)} lượt`}>
              <span className="report-bar-track" aria-hidden="true">
                <span style={{ height: `${day.count / peak * 100}%` }} />
              </span>
              <time dateTime={day.from}>{shortDate.format(new Date(day.from))}</time>
            </button>)}
          </div>
        </div>}
    </section>
    {showData && <Dialog title="Lượt phát theo ngày" wide onDismiss={() => setShowData(false)}>
        <div className="operations-table-scroll report-days" role="region" aria-label="Bảng lượt phát theo ngày" tabIndex={0}>
          <table className="operations-table">
            <thead><tr><th scope="col" aria-sort="ascending">Ngày</th><th scope="col">Lượt phát</th></tr></thead>
            <tbody>{totals.map(({ from, count }) => <tr key={from}>
              <th scope="row"><time dateTime={from}>{tableDate.format(new Date(from))}</time></th>
              <td>{number.format(count)}</td>
            </tr>)}</tbody>
          </table>
        </div>
    </Dialog>}
  </div>;
}
