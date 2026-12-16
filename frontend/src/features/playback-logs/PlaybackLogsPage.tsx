import { useCallback, useMemo, useState } from "react";
import type { FormEvent } from "react";
import { useApiQuery } from "../../api/useApiQuery";
import type { Device } from "../devices/api";
import { DevicePager } from "../devices/DeviceList";
import { playbackLogErrorMessage, requestPlaybackLabels, requestPlaybackLogs } from "./api";
import type { PlaybackLabels, PlaybackLogQuery } from "./api";
import { parsePlaybackDateFilters } from "./filters";
import type { PlaybackDateErrors } from "./filters";
import { PlaybackDevicePicker } from "./PlaybackDevicePicker";
import { PlaybackLogTable } from "./PlaybackLogTable";
import "./playback-logs.css";

const emptyDates = { from: "", to: "" };
const number = new Intl.NumberFormat("vi-VN");

export function PlaybackLogsPage({ accessToken, onSessionExpired }: {
  accessToken: string;
  onSessionExpired: () => void;
}) {
  const [device, setDevice] = useState<Device>();
  const [dates, setDates] = useState(emptyDates);
  const [errors, setErrors] = useState<PlaybackDateErrors>({});
  const [choosingDevice, setChoosingDevice] = useState(false);
  const [query, setQuery] = useState<PlaybackLogQuery>({ page: 0 });
  const load = useCallback((signal: AbortSignal) => requestPlaybackLogs(accessToken, query, signal),
    [accessToken, query]);
  const { state, previousData, refresh } = useApiQuery(load, onSessionExpired);
  const result = state.status === "ready" ? state.data : undefined;
  const loading = state.status === "loading";
  const pager = result ?? (loading ? previousData : undefined);
  const items = result?.items;

  const names = useMemo<PlaybackLabels>(() => ({ devices: new Map(), media: new Map() }), [accessToken]);
  const loadLabels = useCallback((signal: AbortSignal) => requestPlaybackLabels(accessToken, items ?? [], names, signal),
    [accessToken, items, names]);
  const labels = useApiQuery(loadLabels, onSessionExpired).state;
  const activeFilters = Boolean(query.deviceId || query.from || query.to);

  function applyFilters(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const parsed = parsePlaybackDateFilters(dates);
    if (parsed.errors) {
      setErrors(parsed.errors);
      return;
    }
    setErrors({});
    setQuery({ page: 0, deviceId: device?.deviceId, ...parsed.range });
  }

  function editDate(field: keyof typeof emptyDates, value: string) {
    setDates((previous) => ({ ...previous, [field]: value }));
    setErrors({});
  }

  function reset() {
    setDevice(undefined);
    setDates(emptyDates);
    setErrors({});
    setQuery({ page: 0 });
  }

  return <div className="playback-logs">
    <form className="playback-filters" aria-label="Bộ lọc nhật ký phát" onSubmit={applyFilters}>
      <div className="playback-field playback-field--device">
        <span id="playback-device-label">Thiết bị</span>
        <button className="media-button playback-device-button" type="button" aria-haspopup="dialog"
          aria-labelledby="playback-device-label playback-device-value" onClick={() => setChoosingDevice(true)}>
          <span id="playback-device-value">{device ? `${device.name} · ${device.deviceCode}` : "Tất cả thiết bị"}</span>
        </button>
      </div>
      <div className="playback-field">
        <label htmlFor="playback-from">Bắt đầu từ</label>
        <input id="playback-from" type="datetime-local" step={1} value={dates.from}
          onChange={(event) => editDate("from", event.currentTarget.value)}
          aria-invalid={Boolean(errors.from)}
          aria-describedby={errors.from ? "playback-from-error playback-clock-note" : "playback-clock-note"} />
        {errors.from && <small id="playback-from-error" className="playback-field-error" role="alert">{errors.from}</small>}
      </div>
      <div className="playback-field">
        <label htmlFor="playback-to">Bắt đầu trước</label>
        <input id="playback-to" type="datetime-local" step={1} value={dates.to}
          onChange={(event) => editDate("to", event.currentTarget.value)}
          aria-invalid={Boolean(errors.to)}
          aria-describedby={errors.to ? "playback-to-error playback-clock-note" : "playback-clock-note"} />
        {errors.to && <small id="playback-to-error" className="playback-field-error" role="alert">{errors.to}</small>}
      </div>
      <div className="playback-filter-actions">
        <button type="submit" className="media-button media-button--primary">Áp dụng</button>
        <button type="button" className="media-button" onClick={reset}
          disabled={!activeFilters && !device && !dates.from && !dates.to}>Xóa bộ lọc</button>
      </div>
      <p id="playback-clock-note" className="playback-clock-note">Thời gian hiển thị theo múi giờ của trình duyệt.</p>
    </form>
    <section className="playback-panel" aria-label="Kết quả nhật ký phát">
      <header className="playback-panel-header">
        <p role="status">{result ? `${number.format(result.totalElements)} lượt phát` : "Lượt phát"}</p>
        <button type="button" className="media-button" disabled={loading} onClick={refresh}>Tải lại</button>
      </header>
      <div aria-busy={loading}>
        {(loading || (items && items.length > 0)) && <PlaybackLogTable items={items ?? []}
          labels={labels.status === "ready" ? labels.data : names} loading={loading}
          skeletonRows={previousData?.items.length || 6} />}
        {state.status === "error" && <p className="playback-feedback playback-error" role="alert">
          {playbackLogErrorMessage(state.error)}
        </p>}
        {items?.length === 0 && <div className="playback-feedback">
          <p>{query.page > 0 ? "Trang này không còn lượt phát."
            : activeFilters ? "Không có lượt phát khớp bộ lọc." : "Chưa có lượt phát được ghi nhận."}</p>
          {query.page > 0 && <button type="button" className="media-button"
            onClick={() => setQuery({ ...query, page: 0 })}>Về trang đầu</button>}
        </div>}
      </div>
      {pager && <DevicePager page={pager} disabled={loading} label="Phân trang nhật ký phát"
        onPage={(page) => setQuery({ ...query, page })} />}
    </section>
    {choosingDevice && <PlaybackDevicePicker accessToken={accessToken} onSessionExpired={onSessionExpired}
      selectedId={device?.deviceId} onDismiss={() => setChoosingDevice(false)} onSelect={(selected) => {
        if (selected) names.devices.set(selected.deviceId, selected);
        setDevice(selected);
        setChoosingDevice(false);
      }} />}
  </div>;
}
