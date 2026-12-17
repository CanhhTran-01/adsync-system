import { openDeviceDirectory, writeAtomicFile } from "./device-files.js";
import { isUuid, PlaybackError } from "./media.js";

const batchSize = 100;
const initialRetryDelay = 3000;
const maxRetryDelay = 60000;
const pendingRescanDelay = 5000;
const uploadTimeout = 10000;

export class PlaybackEventOutbox {
  #timer;
  #syncing = false;
  #syncRequested = false;
  #authBlocked = false;
  #retryDelay = initialRetryDelay;
  #syncWarning;

  constructor(deviceId, token, signal, report, {
    storage = globalThis.navigator?.storage, locks = globalThis.navigator?.locks, assignmentVersion = 0,
  } = {}) {
    this.deviceId = deviceId;
    this.token = token;
    this.signal = signal;
    this.report = report;
    this.storage = storage;
    this.locks = locks;
    this.assignmentVersion = assignmentVersion;
    signal.addEventListener("abort", () => clearTimeout(this.#timer), { once: true });
  }

  start(media, startedAt = Date.now()) {
    const event = {
      eventId: crypto.randomUUID(),
      mediaId: media.mediaId,
      campaignId: media.campaignId,
      scheduleEntryId: media.entryId,
      assignmentVersion: this.assignmentVersion,
      startedAt: new Date(startedAt).toISOString(),
    };
    let finish;
    const outcome = new Promise(resolve => { finish = resolve; });
    void this.#record(event, outcome)
      .then(() => this.requestSync())
      .catch(() => this.report("Không ghi được nhật ký phát vào bộ nhớ cục bộ."));
    return result => finish({
      ...event,
      endedAt: new Date(Math.max(startedAt, Date.now())).toISOString(),
      result,
    });
  }

  requestSync(urgent = false) {
    this.#syncRequested = true;
    if (urgent) {
      clearTimeout(this.#timer);
      this.#timer = undefined;
    }
    this.#schedule(0);
  }

  async #directory() {
    if (!this.storage?.getDirectory || !this.locks?.request) {
      throw new PlaybackError("PLAYBACK_STORAGE_UNAVAILABLE", "Trình duyệt không hỗ trợ lưu nhật ký phát cục bộ.");
    }
    const device = await openDeviceDirectory(this.storage, this.deviceId);
    return device.getDirectoryHandle("playback-events", { create: true });
  }

  async #record(event, outcome) {
    const directory = await this.#directory();
    // Tab đang phát giữ khóa của sự kiện để tab khác không kết thúc lượt còn chạy.
    await this.locks.request(this.#eventLock(event.eventId), async () => {
      const file = await directory.getFileHandle(`${event.eventId}.json`, { create: true });
      try {
        await writeAtomicFile(file, JSON.stringify(event));
      } catch {
        this.report("Chưa lưu được lượt đang phát. Simulator sẽ thử ghi lại khi kết thúc.");
      }
      await this.#saveOutcome(file, await outcome);
    });
  }

  async #saveOutcome(file, event) {
    let delay = initialRetryDelay;
    const data = JSON.stringify(event);
    while (true) {
      try {
        await writeAtomicFile(file, data);
        return;
      } catch (error) {
        if (this.signal.aborted) throw error;
        if (delay === initialRetryDelay) this.report("Chưa lưu được kết quả phát. Simulator sẽ thử ghi lại.");
        await waitForStorageRetry(delay, this.signal);
        delay = Math.min(delay * 2, maxRetryDelay);
      }
    }
  }

  #eventLock(eventId) {
    return `adsync-playback-event-${this.deviceId}-${eventId}`;
  }

  #schedule(delay) {
    if (this.signal.aborted || this.#authBlocked || this.#syncing || this.#timer !== undefined) return;
    this.#timer = setTimeout(() => {
      this.#timer = undefined;
      void this.#sync();
    }, delay);
  }

  async #sync() {
    this.#syncing = true;
    this.#syncRequested = false;
    let delay = 0;
    try {
      const directory = await this.#directory();
      const { count, waiting } = await this.locks.request(`adsync-playback-sync-${this.deviceId}`, { signal: this.signal },
        () => this.#drain(directory));
      this.#retryDelay = initialRetryDelay;
      this.#syncWarning = undefined;
      if (waiting) delay = pendingRescanDelay;
      if (count) this.report(`Đã đồng bộ ${count} lượt phát.`);
    } catch (error) {
      if (this.signal.aborted) return;
      this.#authBlocked = error.code === "PLAYBACK_SYNC_AUTH";
      if (!this.#authBlocked) {
        delay = this.#retryDelay;
        this.#retryDelay = Math.min(this.#retryDelay * 2, maxRetryDelay);
      }
      const message = error instanceof PlaybackError
        ? error.message : "Chưa đồng bộ được nhật ký phát. Simulator sẽ thử lại.";
      if (message !== this.#syncWarning) {
        this.#syncWarning = message;
        this.report(message);
      }
    } finally {
      this.#syncing = false;
      if (delay || this.#syncRequested) this.#schedule(delay);
    }
  }

  async #drain(directory) {
    let count = 0;
    while (!this.signal.aborted) {
      const { batch, waiting } = await this.#nextBatch(directory);
      if (batch.length === 0) return { count, waiting };
      this.signal.throwIfAborted();
      await sendPlaybackBatch(this.deviceId, this.token, batch.map(item => item.event), this.signal);
      for (const item of batch) await directory.removeEntry(item.filename);
      count += batch.length;
    }
    return { count, waiting: false };
  }

  async #nextBatch(directory) {
    const batch = [];
    let waiting = false;
    for await (const file of directory.values()) {
      this.signal.throwIfAborted();
      if (file.kind !== "file" || !file.name.endsWith(".json")) continue;
      const id = file.name.slice(0, -5);
      if (!isUuid(id)) continue;
      const event = await this.locks.request(this.#eventLock(id), { ifAvailable: true },
        lock => lock ? recoverEvent(file, id) : undefined);
      if (event === undefined) waiting = true;
      if (event) batch.push({ filename: file.name, event });
      if (batch.length === batchSize) break;
    }
    return { batch, waiting };
  }
}

function waitForStorageRetry(delay, signal) {
  if (signal.aborted) return Promise.resolve();
  return new Promise(resolve => {
    const timer = setTimeout(done, delay);
    signal.addEventListener("abort", done, { once: true });
    function done() {
      clearTimeout(timer);
      signal.removeEventListener("abort", done);
      resolve();
    }
  });
}

async function recoverEvent(file, eventId) {
  const content = await (await file.getFile()).text();
  if (!content) return null;
  const event = JSON.parse(content);
  if (event.eventId !== eventId) return null;
  if (event.result) return event;

  // Sau lần đóng đột ngột, chỉ còn thời điểm bắt đầu đã ghi được.
  return { ...event, endedAt: event.startedAt, result: "INTERRUPTED" };
}

async function sendPlaybackBatch(deviceId, token, events, signal) {
  const response = await fetch(`/api/v1/devices/${deviceId}/playback-events`, {
    method: "POST",
    headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
    body: JSON.stringify({ events }),
    credentials: "omit",
    cache: "no-store",
    redirect: "error",
    signal: AbortSignal.any([signal, AbortSignal.timeout(uploadTimeout)]),
  });
  if (response.status !== 200) {
    await response.body?.cancel().catch(() => {});
    if (response.status === 401 || response.status === 403) {
      throw new PlaybackError("PLAYBACK_SYNC_AUTH", "Nhật ký còn trên thiết bị. Kết nối lại bằng token hợp lệ để đồng bộ.");
    }
    throw new Error("Playback batch was not accepted");
  }
  const { inserted, duplicates } = await response.json();
  if (!Number.isSafeInteger(inserted) || inserted < 0 || !Number.isSafeInteger(duplicates)
      || duplicates < 0 || inserted + duplicates !== events.length) {
    throw new Error("Playback batch confirmation is incomplete");
  }
}
