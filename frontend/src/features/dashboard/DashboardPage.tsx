import { useCallback, useMemo } from "react";
import type { ReactNode } from "react";
import type { ActionAccess, WorkspaceAccess } from "../../api/useApiAction";
import { useApiQuery } from "../../api/useApiQuery";
import { PanelFeedback, PanelSkeleton } from "../../components/PanelFeedback";
import { deviceErrorMessage, requestDevices } from "../devices/api";
import { mediaErrorMessage, requestMediaPage } from "../media/api";
import { playbackLogErrorMessage, requestPlaybackLabels, requestPlaybackLogs } from "../playback-logs/api";
import type { PlaybackLabels } from "../playback-logs/api";
import { PlaybackLogTable } from "../playback-logs/PlaybackLogTable";
import { reportPeriods } from "../reports/reportPeriods";
import { requestSchedules, scheduleError, scheduleStatuses } from "../schedules/api";
import "./dashboard.css";

const number = new Intl.NumberFormat("vi-VN");
const statusPoll = { interval: 15_000 };

export function DashboardPage({ isAdmin, ...access }: ActionAccess & { isAdmin: boolean }) {
  const { accessToken, onSessionExpired } = access;
  const loadDevices = useCallback((signal: AbortSignal) => requestDevices(accessToken, 0, signal, 5), [accessToken]);
  const devices = useApiQuery(loadDevices, onSessionExpired, 0, statusPoll);
  const loadToday = useCallback((signal: AbortSignal) => requestPlaybackLogs(accessToken,
    { page: 0, size: 1, ...reportPeriods(new Date(), 1)[0] }, signal), [accessToken]);
  const today = useApiQuery(loadToday, onSessionExpired, 0, statusPoll);

  return <div className="dashboard-page">
    <div className="dashboard-metrics">
      <Metric title={isAdmin ? "Thiết bị trong danh mục" : "Thiết bị được gán"} href="#thiet-bi">
        {devices.state.status === "ready" ? <strong>{number.format(devices.state.data.totalElements)}</strong>
          : devices.state.status === "loading" ? <PanelSkeleton label="Đang đếm thiết bị" lines={1} />
          : <MetricError retry={devices.refresh} />}
      </Metric>
      <Metric title="Lượt phát hôm nay" href="#bao-cao">
        {today.state.status === "ready" ? <strong>{number.format(today.state.data.totalElements)}</strong>
          : today.state.status === "loading" ? <PanelSkeleton label="Đang đếm lượt phát hôm nay" lines={1} />
          : <MetricError retry={today.refresh} />}
      </Metric>
      {isAdmin ? <ReadyMediaMetric {...access} /> : <LatestScheduleMetric {...access} />}
    </div>
    <section className="operations-panel" aria-labelledby="dashboard-devices">
      <header className="operations-panel-header">
        <h2 id="dashboard-devices">Tình trạng thiết bị</h2><a href="#thiet-bi">Xem thiết bị</a>
      </header>
      {devices.state.status === "loading" && <PanelSkeleton label="Đang tải tình trạng thiết bị" />}
      {devices.state.status === "error" && <PanelFeedback retry={devices.refresh}
        message={deviceErrorMessage(devices.state.error, "Không tải được tình trạng thiết bị.")} />}
      {devices.state.status === "ready" && (devices.state.data.items.length === 0
        ? <PanelFeedback message={isAdmin ? "Chưa có thiết bị trong danh mục." : "Bạn chưa được gán thiết bị."} />
        : <ul className="dashboard-devices">
          {devices.state.data.items.map((device) => <li key={device.deviceId}>
            <div><strong>{device.name}</strong><code>{device.deviceCode}</code></div>
            <span className="device-status" data-tone={device.status === "ONLINE" ? "ok" : "neutral"}>
              {device.status === "ONLINE" ? "Trực tuyến" : "Ngoại tuyến"}</span>
          </li>)}
        </ul>)}
    </section>
    <RecentPlayback {...access} />
  </div>;
}

function Metric({ title, href, children }: { title: string; href: string; children: ReactNode }) {
  return <div className="operations-panel dashboard-metric"><a href={href}>{title}</a>{children}</div>;
}

function MetricError({ retry, message = "Tải số liệu thất bại." }: { retry: () => void; message?: string }) {
  return <div className="dashboard-metric-error" role="status">
    <span>{message}</span><button className="media-button" type="button" onClick={retry}>Thử lại</button>
  </div>;
}

function ReadyMediaMetric({ accessToken, onSessionExpired }: WorkspaceAccess) {
  const load = useCallback((signal: AbortSignal) => requestMediaPage(accessToken,
    { page: 0, keyword: "", mediaType: "", processingStatus: "READY" }, signal), [accessToken]);
  const { state, refresh } = useApiQuery(load, onSessionExpired);
  return <Metric title="Media sẵn sàng" href="#media">
    {state.status === "ready" && <strong>{number.format(state.data.totalElements)}</strong>}
    {state.status === "loading" && <PanelSkeleton label="Đang đếm media sẵn sàng" lines={1} />}
    {state.status === "error" && <MetricError retry={refresh} message={mediaErrorMessage(state.error, "list")} />}
  </Metric>;
}

function LatestScheduleMetric({ accessToken, onSessionExpired }: WorkspaceAccess) {
  const load = useCallback((signal: AbortSignal) => requestSchedules(accessToken, 0, signal, 1), [accessToken]);
  const { state, refresh } = useApiQuery(load, onSessionExpired);
  const latest = state.status === "ready" ? state.data.items[0] : undefined;
  return <Metric title="Lịch mới nhất" href="#lich-phat">
    {latest && <><strong>Phiên bản {latest.versionNumber}</strong>
      <small>{scheduleStatuses[latest.status]}{latest.solverScore ? ` · ${latest.solverScore}` : ""}</small></>}
    {state.status === "ready" && !latest && <p className="operations-note">Chưa có lịch phát.</p>}
    {state.status === "loading" && <PanelSkeleton label="Đang tải lịch mới nhất" lines={1} />}
    {state.status === "error" && <MetricError retry={refresh}
      message={scheduleError(state.error, "Không tải được lịch mới nhất.")} />}
  </Metric>;
}

function RecentPlayback({ accessToken, onSessionExpired }: WorkspaceAccess) {
  const load = useCallback((signal: AbortSignal) => requestPlaybackLogs(accessToken, { page: 0, size: 5 }, signal),
    [accessToken]);
  const { state, refresh } = useApiQuery(load, onSessionExpired, 0, statusPoll);
  const items = state.status === "ready" ? state.data.items : undefined;
  const labels = useMemo<PlaybackLabels>(() => ({ devices: new Map(), media: new Map() }), [accessToken]);
  const loadNames = useCallback((signal: AbortSignal) => requestPlaybackLabels(accessToken, items ?? [], labels, signal),
    [accessToken, items, labels]);
  const names = useApiQuery(loadNames, onSessionExpired).state;

  return <section className="operations-panel" aria-labelledby="dashboard-playbacks">
    <header className="operations-panel-header">
      <h2 id="dashboard-playbacks">Lượt phát gần đây</h2><a href="#nhat-ky-phat">Xem nhật ký phát</a>
    </header>
    {state.status === "error" && <PanelFeedback retry={refresh} message={playbackLogErrorMessage(state.error)} />}
    {items?.length === 0 && <PanelFeedback message="Chưa có lượt phát được ghi nhận." />}
    {(state.status === "loading" || (items && items.length > 0)) &&
      <PlaybackLogTable items={items ?? []} loading={state.status === "loading"}
        labels={names.status === "ready" ? names.data : labels} skeletonRows={5} />}
  </section>;
}
