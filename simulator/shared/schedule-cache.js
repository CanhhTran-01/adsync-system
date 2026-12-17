import { downloadError, fetchMedia, isUuid, PlaybackError, validMedia, verifyChecksum } from "./media.js";
import { openDeviceDirectory, writeAtomicFile } from "./device-files.js";

const utcTimestamp = /^(\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2})(?:\.(\d{1,9}))?Z$/;

function utcInstant(value) {
  const matches = typeof value === "string" && utcTimestamp.exec(value);
  if (!matches) return null;
  const milliseconds = Date.parse(value);
  if (!Number.isFinite(milliseconds) || new Date(milliseconds).toISOString().slice(0, 19) !== matches[1]) return null;
  return { milliseconds, order: `${matches[1]}.${(matches[2] ?? "").padEnd(9, "0")}Z` };
}

export function parseSchedule(command) {
  const issuedAt = utcInstant(command.issuedAt)?.order;
  const { scheduleVersionId, entries } = command.payload ?? {};
  if (!issuedAt || !isUuid(scheduleVersionId) || !Array.isArray(entries)) return null;

  const slots = [];
  const ids = new Set();
  for (const entry of entries) {
    if (!validMedia(entry) || !isUuid(entry.entryId)
        || !isUuid(entry.campaignId) || ids.has(entry.entryId)) return null;
    const start = utcInstant(entry.startAt);
    const end = utcInstant(entry.endAt);
    if (!start || !end || end.milliseconds <= start.milliseconds) return null;
    ids.add(entry.entryId);
    slots.push({
      entryId: entry.entryId, mediaId: entry.mediaId, campaignId: entry.campaignId,
      mediaType: entry.mediaType, checksumSha256: entry.checksumSha256.toLowerCase(),
      downloadUrl: entry.downloadUrl, startAt: start.milliseconds, endAt: end.milliseconds,
    });
  }
  slots.sort((first, second) => first.startAt - second.startAt);
  if (slots.some((entry, index) => index > 0 && entry.startAt < slots[index - 1].endAt)) return null;
  return { scheduleVersionId, issuedAt, slots };
}

export class ScheduleCache {
  constructor(deviceId, storage = globalThis.navigator?.storage, locks = globalThis.navigator?.locks,
    assignmentVersion = 0) {
    this.deviceId = deviceId;
    this.storage = storage;
    this.locks = locks;
    // Tái dùng tệp đã xác minh theo SHA-256, chỉ đọc lịch của lần gán hiện tại.
    this.manifestName = assignmentVersion === 0 ? "schedule.json" : `schedule-${assignmentVersion}.json`;
  }

  async restore(signal) {
    return this.#withDeviceDirectory(signal, directory => readManifest(directory, this.manifestName));
  }

  async readMedia(entry) {
    const directory = await this.#deviceDirectory();
    const media = await directory.getDirectoryHandle("media");
    return (await media.getFileHandle(mediaFilename(entry))).getFile();
  }

  async apply(command, schedule, signal, ack) {
    return this.#withDeviceDirectory(signal, async directory => {
      const active = await readManifest(directory, this.manifestName);
      const now = Date.now();
      const receipts = (active?.receipts ?? []).filter(receipt => receipt.expiresAt > now);
      const previous = receipts.find(receipt => receipt.ack.commandId === command.commandId);
      if (previous) return { manifest: active, ack: previous.ack };
      if (isOlder(schedule, command.commandId, active)) {
        return { manifest: active, ack: ack("REJECTED", "STALE_SCHEDULE", "Thiết bị đã áp dụng lịch mới hơn.") };
      }

      // Chỉ thay lịch sau khi mọi tệp đã được kiểm tra và chuyển vào cache.
      await cacheMedia(directory, schedule.slots, signal);
      const expiresAt = Date.parse(command.expiresAt);
      const manifest = {
        commandId: command.commandId,
        scheduleVersionId: schedule.scheduleVersionId,
        issuedAt: schedule.issuedAt,
        entries: schedule.slots.map(({ downloadUrl, ...entry }) => entry),
        receipts: [...receipts, { expiresAt, ack: ack("SUCCEEDED") }],
      };
      const manifestFile = await directory.getFileHandle(this.manifestName, { create: true });
      await writeFile(manifestFile, JSON.stringify(manifest), signal, expiresAt);
      return { manifest, ack: manifest.receipts.at(-1).ack };
    });
  }

  async #deviceDirectory() {
    if (!this.storage?.getDirectory || !this.locks?.request) {
      throw new PlaybackError("CACHE_UNAVAILABLE", "Mở Simulator qua localhost hoặc HTTPS bằng trình duyệt hỗ trợ OPFS.");
    }
    return openDeviceDirectory(this.storage, this.deviceId);
  }

  async #withDeviceDirectory(signal, action) {
    const directory = await this.#deviceDirectory();
    // Các tab cùng thiết bị dùng chung một tệp lịch và một thư mục tệp tạm.
    return this.locks.request(`adsync-schedule-${this.deviceId}`, { signal }, () => action(directory));
  }
}

function isOlder(schedule, commandId, active) {
  return active && (schedule.issuedAt < active.issuedAt
    || (schedule.issuedAt === active.issuedAt && commandId < active.commandId));
}

async function readManifest(directory, manifestName) {
  try {
    const file = await (await directory.getFileHandle(manifestName)).getFile();
    return file.size ? JSON.parse(await file.text()) : null;
  } catch (error) {
    if (error.name === "NotFoundError") return null;
    throw error;
  }
}

async function cacheMedia(directory, entries, signal) {
  const media = await directory.getDirectoryHandle("media", { create: true });
  const temporary = await directory.getDirectoryHandle("temp", { create: true });
  const seen = new Set();
  for (const entry of entries) {
    signal.throwIfAborted();
    const filename = mediaFilename(entry);
    if (seen.has(filename)) continue;
    seen.add(filename);
    if (await isCached(media, filename)) continue;
    await downloadToCache(entry, filename, media, temporary, signal);
  }
}

async function isCached(directory, filename) {
  try {
    const file = await (await directory.getFileHandle(filename)).getFile();
    return file.size > 0;
  } catch (error) {
    if (error.name === "NotFoundError") return false;
    throw error;
  }
}

function mediaFilename(entry) {
  return `${entry.mediaId}-${entry.checksumSha256}`;
}

async function downloadToCache(entry, filename, media, temporary, signal) {
  const name = `${filename}.part`;
  const pending = await temporary.getFileHandle(name, { create: true });
  try {
    const response = await fetchMedia(entry.downloadUrl, signal, "no-store");
    const writable = await pending.createWritable();
    try {
      await response.body.pipeTo(writable, { signal });
    } catch (error) {
      signal.throwIfAborted();
      if (error.name === "QuotaExceededError") throw error;
      throw downloadError(error);
    }
    const downloaded = await pending.getFile();
    await verifyChecksum(downloaded, entry.checksumSha256);
    signal.throwIfAborted();
    if (typeof pending.move === "function") {
      await pending.move(media, filename);
    } else {
      // close() thay tệp đích bằng bản tạm đã ghi đầy đủ trên trình duyệt chưa hỗ trợ move().
      await writeFile(await media.getFileHandle(filename, { create: true }), downloaded, signal);
    }
  } finally {
    await temporary.removeEntry(name).catch(() => {});
  }
}

async function writeFile(file, data, signal, expiresAt = Infinity) {
  await writeAtomicFile(file, data, () => {
    signal.throwIfAborted();
    if (Date.now() >= expiresAt) throw new DOMException("Lệnh đã hết hạn.", "TimeoutError");
  });
}
