import { waitForMqttConfiguration } from "./mqtt-configuration.js";

const get = id => document.getElementById(id);
const connectionKey = "adsync:simulator-connection";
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
  const active = { abort: new AbortController(), pendingAcks: new Map() };
  session = active;
  showConnectionError();
  setConnection("connecting", "Đang lấy cấu hình MQTT");
  try {
    const config = await waitForMqttConfiguration(token, active.abort.signal, () => {
      setConnection("connecting", "Đang chờ duyệt hoặc cấp tài khoản MQTT");
      get("disconnect").textContent = "Hủy kết nối";
    });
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
  active.queue = new PlaybackQueue(deviceId, (media, signal) => render(active, media, signal),
    active.abort.signal, readResults(deviceId),
    results => storeResults(deviceId, results));
  const client = new DeviceClient(url, deviceId, {
    connected: () => {
      if (session !== active) return;
      saveConnection({ token, address: url.href });
      get("device-token").value = "";
      setConnection("online", "Đã kết nối MQTT");
      logEvent("Đã kết nối và đăng ký topic lệnh.");
      for (const result of active.pendingAcks.values()) sendAck(active, result);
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
  get("disconnect").textContent = "Ngắt kết nối";
  setConnection("connecting", "Đang kết nối MQTT");
  try {
    client.connect(username, password);
  } catch {
    closeSession();
    showConnectionError("Không mở được kết nối MQTT qua WebSocket.");
  }
}

function closeSession() {
  const previous = session;
  session = undefined;
  previous?.abort.abort();
  previous?.client?.disconnect();
  setConnection("offline", "Chưa kết nối");
  releaseDisplayed();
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
  if (!command) return;
  const ack = await active.queue.accept(command);
  if (session !== active || !ack) return;
  sendAck(active, ack);
}

function sendAck(active, result) {
  const sent = active.client.acknowledge(result);
  if (sent) active.pendingAcks.delete(result.commandId);
  else active.pendingAcks.set(result.commandId, result);
  const label = sent ? "Đã gửi ACK" : "Chờ kết nối lại để gửi ACK";
  logEvent(`${label} · ${result.status}${result.message ? ` · ${result.message}` : ""}`);
}

async function render(active, media, signal) {
  get("playback-state").textContent = "Đang tải và kiểm tra SHA-256…";
  let objectUrl;
  let element;
  try {
    const blob = await download(media.downloadUrl, signal);
    await verifyChecksum(blob, media.checksumSha256);
    signal.throwIfAborted();
    objectUrl = URL.createObjectURL(blob);
    element = createMedia(media.mediaType, objectUrl);
    await waitForMedia(element, signal);
    signal.throwIfAborted();
    releaseDisplayed();
    get("media-display").replaceChildren(element);
    displayed = { element, objectUrl };
    get("screen-empty").hidden = true;
    get("playing-media").textContent = media.mediaId;
    const label = media.mediaType === "VIDEO" ? "Đang phát video" : "Đang hiển thị ảnh";
    get("playback-state").textContent = label;
    logEvent(`${label} · SHA-256 hợp lệ.`);
    if (element instanceof HTMLVideoElement) {
      element.addEventListener("ended", () => {
        if (displayed?.element === element) get("playback-state").textContent = "Đã phát hết video";
      });
    }
  } catch (error) {
    if (objectUrl) releaseMedia(element, objectUrl);
    if (session === active) {
      get("playback-state").textContent = displayed ? "Giữ nội dung đang hiển thị" : "Chưa phát được media";
    }
    throw error;
  }
}

async function download(url, signal) {
  try {
    const response = await fetch(url, { credentials: "omit", signal });
    if (!response.ok) throw new Error();
    return await response.blob();
  } catch (error) {
    if (signal.aborted) throw error;
    throw new PlaybackError("DOWNLOAD_FAILED", "Không tải được media từ MinIO. Kiểm tra địa chỉ tải và CORS.");
  }
}

function createMedia(type, url) {
  const element = document.createElement(type === "VIDEO" ? "video" : "img");
  if (element instanceof HTMLVideoElement) {
    element.controls = true;
    element.muted = true;
    element.playsInline = true;
  } else {
    element.alt = "Nội dung quảng cáo";
  }
  element.src = url;
  return element;
}

async function waitForMedia(element, signal) {
  signal.throwIfAborted();
  let rejectAbort;
  const aborted = new Promise((_, reject) => { rejectAbort = reject; });
  const cancel = () => rejectAbort(signal.reason);
  signal.addEventListener("abort", cancel, { once: true });
  try {
    const ready = element instanceof HTMLVideoElement ? element.play() : element.decode();
    await Promise.race([ready, aborted]);
  } catch (error) {
    if (element instanceof HTMLVideoElement && !signal.aborted
        && (error.name === "NotSupportedError" || element.error?.code === MediaError.MEDIA_ERR_SRC_NOT_SUPPORTED)) {
      throw new PlaybackError("UNSUPPORTED_CODEC", "Trình duyệt không hỗ trợ codec của video. Thử MP4 mã hóa H.264.");
    }
    throw error;
  } finally {
    signal.removeEventListener("abort", cancel);
  }
}

function releaseDisplayed() {
  if (!displayed) return;
  releaseMedia(displayed.element, displayed.objectUrl);
  get("media-display").replaceChildren();
  displayed = undefined;
}

function releaseMedia(element, url) {
  if (element instanceof HTMLVideoElement) element.pause();
  element?.removeAttribute("src");
  if (element instanceof HTMLVideoElement) element.load();
  URL.revokeObjectURL(url);
}

function formatTime(value) {
  return new Date(value).toLocaleTimeString("vi-VN");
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

const uuidPattern = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/;

export class PlaybackError extends Error {
  constructor(code, message) {
    super(message);
    this.code = code;
  }
}

export function parseCommand(body, deviceId) {
  try {
    const command = JSON.parse(body);
    if (command?.deviceId === deviceId && typeof command.commandId === "string"
        && uuidPattern.test(command.commandId)) {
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

  constructor(deviceId, render, signal, results = new Map(), store = () => {}) {
    this.deviceId = deviceId;
    this.render = render;
    this.signal = signal;
    this.results = results;
    this.store = store;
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
      if (result && expiresAt > Date.now()) {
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
    const ack = (status, errorCode, message) => ({
      commandId: command.commandId, deviceId: this.deviceId, status,
      processedAt: new Date().toISOString(), errorCode, message,
    });
    const expiresAt = Date.parse(command.expiresAt);
    if (!Number.isFinite(expiresAt)) return ack("REJECTED", "INVALID_COMMAND", "Lệnh thiếu hạn dùng hợp lệ.");
    const remaining = expiresAt - Date.now();
    if (remaining <= 0) return ack("EXPIRED", "COMMAND_EXPIRED", "Lệnh đã hết hạn.");
    if (command.type !== "PLAY" || !validMedia(command.payload)) {
      return ack("REJECTED", "INVALID_MEDIA", "Lệnh phát hoặc media không hợp lệ.");
    }

    const deadline = AbortSignal.timeout(Math.min(remaining, 2147483647));
    try {
      await this.render(command.payload, AbortSignal.any([this.signal, deadline]));
      return ack("SUCCEEDED");
    } catch (error) {
      if (this.signal.aborted) return null;
      if (deadline.aborted) return ack("EXPIRED", "COMMAND_EXPIRED", "Lệnh hết hạn trong khi tải hoặc phát.");
      if (error instanceof PlaybackError) return ack("FAILED", error.code, error.message);
      return ack("FAILED", "PLAYBACK_FAILED", "Không mở được media trên trình duyệt này.");
    }
  }
}

function validMedia(media) {
  if (!media || !["VIDEO", "IMAGE"].includes(media.mediaType)
      || !uuidPattern.test(media.mediaId) || !/^[0-9a-f]{64}$/i.test(media.checksumSha256)) return false;
  try {
    const url = new URL(media.downloadUrl);
    return ["http:", "https:"].includes(url.protocol) && !url.username && !url.password;
  } catch {
    return false;
  }
}

export async function verifyChecksum(blob, expected) {
  const hash = await crypto.subtle.digest("SHA-256", await blob.arrayBuffer());
  const actual = Array.from(new Uint8Array(hash), byte => byte.toString(16).padStart(2, "0")).join("");
  if (actual !== expected.toLowerCase()) {
    throw new PlaybackError("CHECKSUM_MISMATCH", "SHA-256 của tệp tải về không khớp.");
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
  get("fullscreen").addEventListener("click", () => {
    get("screen").requestFullscreen().catch(() => logEvent("Trình duyệt không cho mở toàn màn hình."));
  });
  window.addEventListener("pagehide", closeSession);
  window.addEventListener("pageshow", (event) => {
    if (event.persisted && !session) restoreConnection();
  });
  restoreConnection();
}
