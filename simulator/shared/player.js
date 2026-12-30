import { readDeviceAssignment, waitForMqttConfiguration } from "./mqtt-configuration.js";
import { downloadError, fetchMedia, isUuid, PlaybackError, validMedia, verifyChecksum } from "./media.js";
import { openMjpeg } from "./mjpeg.js";
import { PlaybackEventOutbox } from "./playback-events.js";
import { parseSchedule, ScheduleCache } from "./schedule-cache.js";
import { SchedulePlayback } from "./schedule-playback.js";

export { PlaybackError, verifyChecksum } from "./media.js";

const get = id => document.getElementById(id);
const instance = globalThis.document?.documentElement.dataset.simulator;
const connectionKey = instance ? `adsync:simulator-connection:${instance}` : "adsync:simulator-connection";
const playbackAudio = { muted: false, volume: 1 };
let session;
let displayed;

function connectDevice(event) {
  event.preventDefault();
  if (session) return;
  const values = new FormData(event.currentTarget);
  void connectWithToken(values.get("deviceToken").trim(), values.get("brokerUrl"));
}

async function connectWithToken(token, address) {
  if (!/^[A-Za-z0-9_-]{43}$/.test(token)) {
    showConnectionError("Điền đúng token thiết bị do quản trị viên cấp.");
    return;
  }
  const url = brokerUrl(address);
  if (!url) {
    showConnectionError("Điền địa chỉ broker bắt đầu bằng ws:// hoặc wss://.");
    return;
  }
  if (!globalThis.crypto?.subtle) {
    showConnectionError("Mở trang qua localhost hoặc HTTPS để xác minh SHA-256.");
    return;
  }
  const active = { abort: new AbortController(), pendingAcks: new Map(), token, address: url.href };
  session = active;
  showConnectionError();
  setConnection("connecting", "Đang lấy cấu hình MQTT");
  try {
    const config = await waitForMqttConfiguration(token, active.abort.signal, () => {
      setConnection("connecting", "Đang chờ cấp tài khoản MQTT");
      get("disconnect").textContent = "Hủy kết nối";
    });
    active.assignment = await readDeviceAssignment(token, active.abort.signal);
    if (session === active) startSession(active, url, token, config);
  } catch (error) {
    if (session !== active) return;
    if (error.status === 401) saveConnection();
    closeSession();
    showConnectionError(error.message);
  }
}

function brokerUrl(value) {
  try {
    const url = new URL(value.trim());
    if (["ws:", "wss:"].includes(url.protocol) && !url.username && !url.password && !url.hash) return url;
  } catch {
    // Báo lỗi ngay tại biểu mẫu kết nối.
  }
  return null;
}

function startSession(active, url, token, { deviceId, username, password }) {
  startPlayback(active, deviceId, token);
  const client = new DeviceClient(url, deviceId, {
    connected: () => {
      if (session !== active) return;
      saveConnection({ token, address: url.href });
      get("device-token").value = "";
      setConnection("online", "Đã kết nối MQTT");
      logEvent("Đã kết nối và đăng ký topic lệnh.");
      for (const result of active.pendingAcks.values()) sendAck(active, result);
      active.playbackEvents.requestSync(true);
      void refreshAssignment(active);
    },
    reconnecting: () => {
      if (session !== active) return;
      setConnection("connecting", "Đang kết nối lại");
      logEvent("Mất kết nối MQTT. Đang kết nối lại.");
    },
    failed: message => {
      if (session !== active) return;
      closeSession();
      showConnectionError(message);
    },
    heartbeat: value => {
      get("last-heartbeat").textContent = `Heartbeat ${formatTime(value)}`;
    },
    command: body => void handleCommand(active, deviceId, body),
  });
  active.client = client;
  const assignmentTimer = setInterval(() => void refreshAssignment(active), 5000);
  active.abort.signal.addEventListener("abort", () => clearInterval(assignmentTimer), { once: true });
  get("disconnect").textContent = "Ngắt kết nối";
  setConnection("connecting", "Đang kết nối MQTT");
  try {
    client.connect(username, password);
  } catch {
    closeSession();
    showConnectionError("Không mở được kết nối MQTT qua WebSocket.");
  }
}

function startPlayback(active, deviceId, token) {
  const { signal } = active.abort;
  const { assignmentVersion, assigned } = active.assignment;
  active.playbackEvents = new PlaybackEventOutbox(deviceId, token, signal, message => {
    if (session === active) logEvent(message);
  }, { assignmentVersion });
  active.playbackEvents.requestSync();
  if (!assigned) {
    get("playback-state").textContent = "Đang chờ gán thiết bị";
    return;
  }
  const resultsKey = assignmentVersion === 0 ? deviceId : `${deviceId}:${assignmentVersion}`;
  active.cache = new ScheduleCache(deviceId, navigator.storage, navigator.locks, assignmentVersion);
  active.playback = new SchedulePlayback(signal, {
    play: (entry, rendering) => render(active, entry, rendering, "schedule"),
    clear: clearScheduledMedia,
    onError: error => logEvent(error instanceof PlaybackError
      ? error.message : "Không phát được media trong cache ở khung giờ này."),
  });
  const restored = active.cache.restore(signal).then(manifest => {
    activateSchedule(active, manifest);
  }).catch(() => {
    if (session === active) logEvent("Không đọc được lịch đã lưu trong trình duyệt.");
  });
  active.queue = new PlaybackQueue(deviceId,
    (media, rendering) => active.playback.playManually(() => render(active, media, rendering)),
    signal, readResults(resultsKey), results => storeResults(resultsKey, results),
    async (command, schedule, applying, ack) => {
      await restored;
      applying.throwIfAborted();
      const result = await active.cache.apply(command, schedule, applying, ack);
      activateSchedule(active, result.manifest);
      return result.ack;
    });
}

function activateSchedule(active, manifest) {
  if (session !== active || !manifest || active.scheduleCommandId === manifest.commandId) return;
  active.scheduleCommandId = manifest.commandId;
  logEvent(`Đã áp dụng lịch ${manifest.scheduleVersionId} · ${manifest.entries.length} lượt phát.`);
  if (!displayed) get("playback-state").textContent = "Đang chờ khung giờ phát";
  active.playback.replace(manifest.entries);
}

function closeSession() {
  const previous = session;
  session = undefined;
  previous?.abort.abort();
  previous?.client?.disconnect();
  setConnection("offline", "Chưa kết nối");
  releaseDisplayed("INTERRUPTED");
  get("screen-empty").hidden = false;
  get("playback-state").textContent = "Đang chờ lệnh";
  get("playing-media").textContent = "";
  get("last-heartbeat").textContent = "Heartbeat chưa gửi";
}

function saveConnection(connection) {
  try {
    if (connection) sessionStorage.setItem(connectionKey, JSON.stringify(connection));
    else sessionStorage.removeItem(connectionKey);
  } catch {
    // Trình duyệt có thể chặn bộ nhớ theo tab.
  }
}

function restoreConnection() {
  try {
    const connection = JSON.parse(sessionStorage.getItem(connectionKey));
    if (typeof connection?.token === "string" && typeof connection.address === "string") {
      get("broker-url").value = connection.address;
      get("device-token").value = connection.token;
      void connectWithToken(connection.token, connection.address);
    }
  } catch {
    // Biểu mẫu vẫn dùng được khi không có cấu hình đã lưu.
  }
}

function setConnection(state, text) {
  const label = get("connection-state");
  label.dataset.state = state;
  label.textContent = text;
  const active = state !== "offline";
  get("mqtt-settings").hidden = active;
  get("screen-connect-hint").hidden = active;
  for (const input of get("mqtt-form").querySelectorAll("input")) input.disabled = active;
  get("connect").hidden = active;
  get("disconnect").hidden = !active;
}

function showConnectionError(message) {
  const label = get("mqtt-error");
  label.textContent = message || "";
  label.hidden = !message;
}

async function handleCommand(active, deviceId, body) {
  const command = parseCommand(body, deviceId);
  if (!command || !await refreshAssignment(active)) return;
  if (!active.assignment.assigned
      || (command.assignmentVersion ?? 0) !== active.assignment.assignmentVersion) return;
  const ack = await active.queue.accept(command);
  if (session !== active || !ack) return;
  sendAck(active, ack);
}

function refreshAssignment(active) {
  if (session !== active || navigator.onLine === false) return Promise.resolve(false);
  active.assignmentCheck ??= readDeviceAssignment(active.token, active.abort.signal).then(next => {
    if (session !== active) return false;
    if (next.assignmentVersion === active.assignment.assignmentVersion && next.assigned === active.assignment.assigned) {
      return true;
    }
    // Dừng phát và bỏ hàng đợi ACK cũ trước khi khôi phục lịch của lần gán mới.
    closeSession();
    logEvent(next.assigned ? "Đã cập nhật lần gán thiết bị." : "Đã bỏ gán. Dừng nội dung của lần gán trước.");
    void connectWithToken(active.token, active.address);
    return false;
  }).catch(error => {
    if (session === active && error.status === 401) {
      saveConnection();
      closeSession();
      showConnectionError(error.message);
    }
    return false;
  }).finally(() => {
    active.assignmentCheck = undefined;
  });
  return active.assignmentCheck;
}

function sendAck(active, result) {
  const sent = active.client.acknowledge(result);
  if (sent) active.pendingAcks.delete(result.commandId);
  else active.pendingAcks.set(result.commandId, result);
  const label = sent ? "Đã gửi ACK" : "Chờ kết nối lại để gửi ACK";
  logEvent(`${label} · ${result.status}${result.message ? ` · ${result.message}` : ""}`);
}

export async function render(active, media, signal, source = "manual") {
  const scheduled = source === "schedule";
  const loadingStartedAt = Date.now();
  if (!scheduled) get("playback-state").textContent = "Đang tải và kiểm tra SHA-256…";
  let player;
  try {
    const blob = scheduled
      ? await active.cache.readMedia(media)
      : await downloadVerified(media, signal);
    signal.throwIfAborted();
    player = await createPlayer(media.mediaType, blob, signal);
    const started = await startPlayer(player, signal, scheduled ? media.startAt : undefined);
    signal.throwIfAborted();
    if (scheduled && (!started || Date.now() >= media.endAt)) {
      releaseMedia(player);
      active.playbackEvents.start(media, loadingStartedAt)("INTERRUPTED");
      return;
    }
  } catch (error) {
    if (player) releaseMedia(player);
    active.playbackEvents.start(media, loadingStartedAt)(signal.aborted ? "INTERRUPTED" : "FAILED");
    if (session === active && (!scheduled || !signal.aborted)) {
      get("playback-state").textContent = displayed ? "Giữ nội dung đang hiển thị" : "Chưa phát được media";
    }
    throw error;
  }
  showPlayback(active, media, player, source);
}

async function createPlayer(type, blob, signal) {
  const mjpeg = type === "VIDEO" && await openMjpeg(blob, signal);
  if (mjpeg) return { element: mjpeg.element, mjpeg };
  const objectUrl = URL.createObjectURL(blob);
  return { element: createMedia(type, objectUrl), objectUrl };
}

async function startPlayer({ element, mjpeg }, signal, startAt) {
  signal.throwIfAborted();
  if (mjpeg) return mjpeg.play(startAt);
  if (startAt !== undefined && element instanceof HTMLMediaElement) {
    element.currentTime = Math.max(0, (Date.now() - startAt) / 1000);
  }
  await waitForMedia(element, signal);
  return true;
}

function showPlayback(active, media, player, source) {
  releaseDisplayed();
  const { element, mjpeg } = player;
  get("media-display").replaceChildren(element);
  const repeat = source === "manual" && media.mediaType === "VIDEO";
  const playback = { ...player, source, endAt: media.endAt, finish: active.playbackEvents.start(media) };
  displayed = playback;
  get("screen-empty").hidden = true;
  get("playing-media").textContent = media.mediaId;
  const label = repeat ? "Đang phát lặp video"
    : { VIDEO: "Đang phát video", IMAGE: "Đang hiển thị ảnh", AUDIO: "Đang phát âm thanh" }[media.mediaType];
  get("playback-state").textContent = label;
  logEvent(source === "schedule" ? `${label} theo lịch · Từ cache.` : `${label} · SHA-256 hợp lệ.`);
  const fail = () => {
    if (displayed !== playback || !playback.finish) return;
    finishPlayback(playback, "FAILED");
    get("playback-state").textContent = "Phát media thất bại";
    logEvent("Media đang phát gặp lỗi.");
  };
  element.addEventListener("error", fail, { once: true });
  if (element instanceof HTMLMediaElement) rememberPlaybackAudio(element);
  if (mjpeg || element instanceof HTMLMediaElement) {
    // Thuộc tính loop bỏ qua sự kiện ended, nên tự phát lại để ghi riêng từng lượt.
    element.addEventListener("ended", () => {
      if (displayed !== playback || !playback.finish) return;
      finishPlayback(playback, "COMPLETED");
      if (repeat) {
        void replayVideo(playback, active.playbackEvents.start(media), fail);
        return;
      }
      get("playback-state").textContent = media.mediaType === "VIDEO" ? "Đã phát hết video" : "Đã phát hết âm thanh";
    });
  }
}

async function replayVideo(playback, finish, fail) {
  playback.finish = finish;
  try {
    if (playback.mjpeg) {
      await playback.mjpeg.play();
    } else {
      playback.element.currentTime = 0;
      await playback.element.play();
    }
  } catch {
    if (playback.finish === finish) fail();
  }
}

function finishPlayback(playback, result) {
  playback.finish?.(result);
  playback.finish = undefined;
}

function rememberPlaybackAudio(element) {
  let lastMuted = element.muted;
  element.addEventListener("volumechange", () => {
    if (displayed?.element !== element) return;
    playbackAudio.volume = element.volume;
    // Chỉ ghi lựa chọn mới khi trạng thái tắt tiếng đổi sau khi hiện trình phát.
    if (element.muted !== lastMuted) {
      lastMuted = element.muted;
      playbackAudio.muted = lastMuted;
    }
  });
}

async function downloadVerified(media, signal) {
  const response = await fetchMedia(media.downloadUrl, signal);
  let blob;
  try {
    blob = await response.blob();
  } catch (error) {
    signal.throwIfAborted();
    throw downloadError(error);
  }
  await verifyChecksum(blob, media.checksumSha256);
  return blob;
}

function createMedia(type, url) {
  const element = document.createElement({ VIDEO: "video", IMAGE: "img", AUDIO: "audio" }[type]);
  if (element instanceof HTMLMediaElement) {
    element.controls = true;
    element.muted = playbackAudio.muted;
    element.volume = playbackAudio.volume;
    if (element instanceof HTMLVideoElement) element.playsInline = true;
  } else {
    element.alt = "Nội dung quảng cáo";
  }
  element.src = url;
  return element;
}

async function playMedia(element, signal) {
  try {
    await element.play();
  } catch (error) {
    signal.throwIfAborted();
    if (error.name !== "NotAllowedError" || element.muted) throw error;
    // Nếu trình duyệt chặn tự phát có tiếng, tắt tiếng cho riêng lượt này.
    element.muted = true;
    await element.play();
  }
}

async function waitForMedia(element, signal) {
  signal.throwIfAborted();
  let rejectAbort;
  const aborted = new Promise((_, reject) => { rejectAbort = reject; });
  const cancel = () => rejectAbort(signal.reason);
  signal.addEventListener("abort", cancel, { once: true });
  try {
    const ready = element instanceof HTMLMediaElement ? playMedia(element, signal) : element.decode();
    await Promise.race([ready, aborted]);
  } catch (error) {
    if (element instanceof HTMLMediaElement && !signal.aborted
        && (error.name === "NotSupportedError" || element.error?.code === MediaError.MEDIA_ERR_SRC_NOT_SUPPORTED)) {
      const message = element instanceof HTMLVideoElement
        ? "Trình duyệt không hỗ trợ codec của video. Thử MP4 mã hóa H.264."
        : "Trình duyệt không hỗ trợ codec của tệp âm thanh.";
      throw new PlaybackError("UNSUPPORTED_CODEC", message);
    }
    throw error;
  } finally {
    signal.removeEventListener("abort", cancel);
  }
}

function clearScheduledMedia() {
  if (displayed?.source !== "schedule") return;
  releaseDisplayed();
  get("screen-empty").hidden = false;
  get("playback-state").textContent = "Đang chờ khung giờ phát";
  get("playing-media").textContent = "";
}

function releaseDisplayed(result) {
  if (!displayed) return;
  const playback = displayed;
  const { element, source, endAt } = playback;
  displayed = undefined;
  const completed = element.ended || (source === "schedule" ? Date.now() >= endAt : element instanceof HTMLImageElement);
  finishPlayback(playback, result ?? (completed ? "COMPLETED" : "INTERRUPTED"));
  releaseMedia(playback);
  get("media-display").replaceChildren();
}

function releaseMedia({ element, objectUrl, mjpeg }) {
  if (mjpeg) return mjpeg.stop();
  if (element instanceof HTMLMediaElement) element.pause();
  element?.removeAttribute("src");
  if (element instanceof HTMLMediaElement) element.load();
  URL.revokeObjectURL(objectUrl);
}

function formatTime(value) {
  return new Date(value).toLocaleTimeString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" });
}

function logEvent(text) {
  const list = get("events");
  list.querySelector(".event-empty")?.remove();
  const row = document.createElement("li");
  const time = document.createElement("time");
  time.dateTime = new Date().toISOString();
  time.textContent = formatTime(time.dateTime);
  const description = document.createElement("span");
  description.textContent = text;
  row.append(time, description);
  list.prepend(row);
  if (list.children.length > 12) list.lastElementChild.remove();
}

class DeviceClient {
  #heartbeatTimer;
  #client;
  #stopped = false;

  constructor(url, deviceId, events) {
    this.url = url;
    this.deviceId = deviceId;
    this.events = events;
    this.topic = `adsync/devices/${deviceId}`;
  }

  connect(username, password) {
    const client = new globalThis.Paho.Client(this.url.href, this.deviceId);
    this.#client = client;
    client.onConnected = () => this.#subscribe();
    client.onConnectionLost = () => {
      this.#stopHeartbeat();
      if (!this.#stopped) this.events.reconnecting();
    };
    client.onMessageArrived = message => {
      if (!this.#stopped && !message.retained && message.destinationName === `${this.topic}/commands`
          && message.payloadBytes.byteLength <= 8192) {
        this.events.command(message.payloadString);
      }
    };
    client.connect({
      userName: username,
      password,
      mqttVersion: 4,
      useSSL: this.url.protocol === "wss:",
      keepAliveInterval: 15,
      timeout: 8,
      reconnect: true,
      cleanSession: true,
      onFailure: () => this.events.failed("Không kết nối được MQTT. Kiểm tra địa chỉ WebSocket và cấu hình broker."),
    });
  }

  #subscribe() {
    if (this.#stopped) return;
    this.#client.subscribe(`${this.topic}/commands`, {
      qos: 1,
      onSuccess: ({ grantedQos }) => {
        if (this.#stopped) return;
        if (grantedQos?.[0] !== 1) {
          this.events.failed("Không được đăng ký topic lệnh với QoS 1.");
          return;
        }
        this.events.connected();
        this.#sendHeartbeat();
        this.#heartbeatTimer = setInterval(() => this.#sendHeartbeat(), 10000);
      },
      onFailure: () => this.events.failed("Không đăng ký được topic lệnh của thiết bị."),
    });
  }

  #sendHeartbeat() {
    const sentAt = new Date().toISOString();
    if (this.#send("heartbeat", { deviceId: this.deviceId, sentAt, softwareVersion: "web-demo/0.1.0" })) {
      this.events.heartbeat(sentAt);
    }
  }

  acknowledge(payload) {
    return this.#send("acknowledgements", payload);
  }

  #send(suffix, body) {
    if (this.#stopped || !this.#client.isConnected()) return false;
    try {
      this.#client.send(`${this.topic}/${suffix}`, JSON.stringify(body), 1, false);
      return true;
    } catch {
      return false;
    }
  }

  #stopHeartbeat() {
    clearInterval(this.#heartbeatTimer);
  }

  disconnect() {
    this.#stopped = true;
    this.#stopHeartbeat();
    try {
      this.#client?.disconnect();
    } catch {
      // Paho có thể đã đóng socket sau khi mất kết nối.
    }
  }
}

export function parseCommand(body, deviceId) {
  try {
    const command = JSON.parse(body);
    if (command?.deviceId === deviceId && isUuid(command.commandId)) {
      return command;
    }
  } catch {
    // Payload không có ID lệnh hợp lệ thì không thể xác nhận.
  }
  return null;
}

export class PlaybackQueue {
  #pending = new Map();
  #tail = Promise.resolve();

  constructor(deviceId, render, signal, results = new Map(), store = () => {}, applySchedule) {
    this.deviceId = deviceId;
    this.render = render;
    this.signal = signal;
    this.results = results;
    this.store = store;
    this.applySchedule = applySchedule;
  }

  accept(command) {
    const now = Date.now();
    for (const [id, result] of this.results) {
      if (result.expiresAt <= now) this.results.delete(id);
    }
    const id = command.commandId;
    if (this.results.has(id)) return Promise.resolve(this.results.get(id).ack);
    if (this.#pending.has(id)) return this.#pending.get(id);

    // Xử lý tuần tự để lệnh đến sau không bị lệnh tải chậm hơn ghi đè.
    const work = this.#tail.then(() => this.#execute(command)).then(result => {
      this.#pending.delete(id);
      const expiresAt = Date.parse(command.expiresAt);
      // ACK thành công của lịch đã được lưu cùng lịch trong OPFS.
      if (result && expiresAt > Date.now()
          && (command.type !== "PUBLISH_SCHEDULE" || result.status !== "SUCCEEDED")) {
        this.results.set(id, { ack: result, expiresAt });
        this.store(this.results);
      }
      return result;
    });
    this.#pending.set(id, work);
    this.#tail = work;
    return work;
  }

  async #execute(command) {
    if (this.signal.aborted) return null;
    const ack = (status, errorCode, message) => {
      const result = { commandId: command.commandId, deviceId: this.deviceId, status,
        processedAt: new Date().toISOString() };
      if (errorCode) Object.assign(result, { errorCode, message });
      return result;
    };
    const expiresAt = Date.parse(command.expiresAt);
    if (!Number.isFinite(expiresAt)) return ack("REJECTED", "INVALID_COMMAND", "Lệnh thiếu hạn dùng hợp lệ.");
    const remaining = expiresAt - Date.now();
    if (remaining <= 0) return ack("EXPIRED", "COMMAND_EXPIRED", "Lệnh đã hết hạn.");
    const publication = command.type === "PUBLISH_SCHEDULE";
    const schedule = publication ? parseSchedule(command) : null;
    if (publication && (!schedule || !this.applySchedule)) {
      return ack("REJECTED", "INVALID_SCHEDULE", "Lệnh thiếu lịch phát hợp lệ cho thiết bị.");
    }
    if (!publication && (command.type !== "PLAY" || !validMedia(command.payload)
        || command.payload.mediaType === "AUDIO")) {
      return ack("REJECTED", "INVALID_MEDIA", "Lệnh phát hoặc media không hợp lệ.");
    }

    const deadline = AbortSignal.timeout(Math.min(remaining, 2147483647));
    const signal = AbortSignal.any([this.signal, deadline]);
    try {
      if (publication) return await this.applySchedule(command, schedule, signal, ack);
      await this.render(command.payload, signal);
      return ack("SUCCEEDED");
    } catch (error) {
      if (this.signal.aborted) return null;
      if (deadline.aborted || Date.now() >= expiresAt) {
        return ack("EXPIRED", "COMMAND_EXPIRED", "Lệnh hết hạn trong khi tải hoặc phát.");
      }
      if (error instanceof PlaybackError) return ack("FAILED", error.code, error.message);
      if (publication) return ack("FAILED", "SCHEDULE_CACHE_FAILED", "Không lưu được lịch hoặc media vào cache.");
      return ack("FAILED", "PLAYBACK_FAILED", "Không mở được media trên trình duyệt này.");
    }
  }
}

function readResults(deviceId) {
  try {
    return new Map(JSON.parse(sessionStorage.getItem(`adsync-acks:${deviceId}`) || "[]"));
  } catch {
    return new Map();
  }
}

function storeResults(deviceId, results) {
  try {
    sessionStorage.setItem(`adsync-acks:${deviceId}`, JSON.stringify([...results]));
  } catch {
    // Bộ nhớ trong phiên hiện tại vẫn dùng để loại bỏ lệnh trùng.
  }
}

if (typeof document !== "undefined") {
  get("mqtt-form").addEventListener("submit", connectDevice);
  get("disconnect").addEventListener("click", () => {
    saveConnection();
    get("device-token").value = "";
    closeSession();
    logEvent("Đã ngắt kết nối MQTT.");
  });
  const screen = get("screen");
  const fullscreen = get("fullscreen");
  fullscreen.addEventListener("click", async () => {
    try {
      if (document.fullscreenElement === screen) await document.exitFullscreen();
      else await screen.requestFullscreen();
    } catch {
      logEvent("Không chuyển được chế độ toàn màn hình.");
    }
  });
  document.addEventListener("fullscreenchange", () => {
    fullscreen.setAttribute("aria-pressed", String(document.fullscreenElement === screen));
  });
  window.addEventListener("pagehide", closeSession);
  window.addEventListener("online", () => {
    if (!session?.assignment) return;
    session.playbackEvents?.requestSync(true);
    void refreshAssignment(session);
  });
  window.addEventListener("pageshow", (event) => {
    if (event.persisted && !session) restoreConnection();
  });
  restoreConnection();
}
