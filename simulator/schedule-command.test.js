import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import test from "node:test";
import { PlaybackQueue } from "./player.js";
import { parseSchedule, ScheduleCache } from "./schedule-cache.js";
import { SchedulePlayback, scheduledSlot } from "./schedule-playback.js";

const uuid = number => `00000000-0000-0000-0000-${String(number).padStart(12, "0")}`;
const checksum = content => createHash("sha256").update(content).digest("hex");
const deviceId = uuid(1);
const media = content => ({
  mediaId: uuid(5),
  campaignId: uuid(6),
  downloadUrl: `https://storage.example/image.png?url=${content}`,
  mediaType: "IMAGE",
  checksumSha256: checksum(content),
});
const start = Date.parse("2030-01-01T12:00:00Z");
const slot = (entryId, seconds, content = "demo") => ({
  ...media(content), entryId: uuid(entryId),
  startAt: new Date(start + seconds * 1000).toISOString(),
  endAt: new Date(start + (seconds + 10) * 1000).toISOString(),
});
const publish = (number, issuedAt, entries) => ({
  commandId: uuid(number), deviceId, issuedAt, type: "PUBLISH_SCHEDULE",
  expiresAt: new Date(Date.now() + 30000).toISOString(),
  payload: { scheduleVersionId: uuid(number + 100), entries },
});

test("validates schedule entries and orders consecutive slots", () => {
  const command = publish(20, "2026-12-16T12:00:00.123456Z", [slot(12, 10), slot(11, 0)]);
  const parsed = parseSchedule(command);
  assert.deepEqual(parsed.slots.map(entry => entry.entryId), [uuid(11), uuid(12)]);
  assert.equal(parsed.issuedAt, "2026-12-16T12:00:00.123456000Z");
  assert.equal(parseSchedule(publish(20, command.issuedAt, [slot(11, 0), slot(12, 9)])), null);
  assert.equal(parseSchedule(publish(20, command.issuedAt, [slot(11, 0), slot(11, 10)])), null);
  assert.equal(parseSchedule(publish(20, command.issuedAt,
    [{ ...slot(11, 0), downloadUrl: "file:///tmp/media" }])), null);
  assert.equal(parseSchedule(publish(20, "2026-02-30T12:00:00Z", [slot(11, 0)])), null);
});

test("commits cache before ACK, replays persisted success and ignores late delivery of older schedules", async t => {
  const fixtures = cacheFixtures(t);
  const { directory, cacheFor, fetches } = fixtures;
  const first = publish(20, "2026-12-16T12:00:00.123456Z", [slot(11, 0), slot(12, 10)]);
  const next = publish(21, "2026-12-16T12:00:00.123457Z", [slot(13, 10)]);
  const stale = publish(22, "2026-12-16T12:00:00.123Z", [slot(14, 0, "stale")]);
  const cache = cacheFor(deviceId);
  const { accept, installations } = queueFor(cache);

  const [result, duplicate] = await Promise.all([accept(first), accept(first)]);
  assert.equal(result.status, "SUCCEEDED");
  assert.deepEqual(result, duplicate);
  assert.equal(installations(), 1);
  const stored = await cache.restore(new AbortController().signal);
  assert.equal(stored.commandId, first.commandId);
  assert.equal(await (await cache.readMedia(stored.entries[0])).text(), "demo");
  assert.equal(JSON.stringify(stored).includes("storage.example"), false);
  assert.equal((await cacheFor(uuid(2)).restore(new AbortController().signal)), null);

  const reopened = queueFor(cacheFor(deviceId));
  assert.equal((await reopened.accept(next)).status, "SUCCEEDED");
  assert.deepEqual(await reopened.accept(first), result);
  assert.equal((await reopened.accept(stale)).errorCode, "STALE_SCHEDULE");
  assert.equal(fetches(), 1);
  assert.equal((await cache.restore(new AbortController().signal)).commandId, next.commandId);
  assert.equal(directory().directories.get("temp").files.size, 0);
});

test("keeps the prior schedule when a new download has the wrong checksum or the manifest commit fails", async t => {
  const { directory, cacheFor } = cacheFixtures(t);
  const cache = cacheFor(deviceId);
  const { accept } = queueFor(cache);
  const first = publish(20, "2026-12-16T12:00:00Z", [slot(11, 0)]);
  assert.equal((await accept(first)).status, "SUCCEEDED");
  const next = publish(21, "2026-12-16T12:01:00Z", [
    { ...slot(13, 0, "other"), checksumSha256: checksum("expected") },
  ]);
  const invalid = await accept(next);
  assert.equal(invalid.status, "FAILED");
  assert.equal(invalid.errorCode, "CHECKSUM_MISMATCH");
  assert.equal(directory().directories.get("temp").files.size, 0);
  assert.equal(directory().directories.get("media").files.size, 1);

  directory().files.get("schedule.json").failWrite = true;
  const noCommit = publish(22, "2026-12-16T12:02:00Z", [slot(14, 0, "other")]);
  const failure = await accept(noCommit);
  assert.equal(failure.status, "FAILED");
  assert.equal(failure.errorCode, "SCHEDULE_CACHE_FAILED");
  assert.equal((await cache.restore(new AbortController().signal)).commandId, first.commandId);
});

test("rejects invalid or expired commands before calling the schedule cache", async t => {
  const { cacheFor, fetches } = cacheFixtures(t);
  const { accept, installations } = queueFor(cacheFor(deviceId));
  const invalid = publish(20, "2026-12-16T12:00:00Z", [slot(11, 0), slot(12, 0)]);
  assert.equal((await accept(invalid)).errorCode, "INVALID_SCHEDULE");
  const expired = { ...publish(21, "2026-12-16T12:00:00Z", [slot(11, 0)]),
    expiresAt: new Date(0).toISOString() };
  assert.equal((await accept(expired)).status, "EXPIRED");
  assert.equal(installations(), 0);
  assert.equal(fetches(), 0);
});

test("starts cached slots at their boundaries and stops during gaps and on disconnect", t => {
  t.mock.timers.enable({ apis: ["Date", "setTimeout"], now: start });
  const controller = new AbortController();
  const played = [];
  const initial = { entryId: uuid(11), startAt: start + 1000, endAt: start + 3000 };
  const adjacent = { entryId: uuid(12), startAt: start + 3000, endAt: start + 4000 };
  const later = { entryId: uuid(13), startAt: start + 6000, endAt: start + 7000 };
  const entries = [initial, adjacent, later];
  let visible;
  let rendering;
  const player = new SchedulePlayback(controller.signal, {
    play: async (entry, signal) => {
      rendering = signal;
      visible = entry;
      played.push(entry);
    },
    clear: () => { visible = undefined; },
    onError: assert.fail,
  });
  assert.deepEqual(scheduledSlot(entries, start), { nextAt: initial.startAt });
  player.replace(entries);
  t.mock.timers.tick(1000);
  assert.equal(visible, initial);
  const firstRender = rendering;
  t.mock.timers.tick(2000);
  assert.equal(firstRender.aborted, true);
  assert.equal(visible, adjacent);
  t.mock.timers.tick(1000);
  assert.equal(visible, undefined);
  controller.abort();
  t.mock.timers.tick(2000);
  assert.deepEqual(played, [initial, adjacent]);
});

function queueFor(cache) {
  let installs = 0;
  const queue = new PlaybackQueue(deviceId, () => assert.fail("Unexpected manual playback"),
    new AbortController().signal, new Map(), () => {},
    async (command, schedule, signal, ack) => {
      installs++;
      return (await cache.apply(command, schedule, signal, ack)).ack;
    });
  return { accept: command => queue.accept(command), installations: () => installs };
}

function cacheFixtures(t) {
  const root = new MemoryDirectory();
  let fetches = 0;
  t.mock.method(globalThis, "fetch", async (url, options) => {
    assert.equal(options.cache, "no-store");
    fetches++;
    return new Response(new URL(url).searchParams.get("url"));
  });
  return {
    cacheFor: id => new ScheduleCache(id, { getDirectory: async () => root },
      { request: async (_, { signal }, action) => { signal.throwIfAborted(); return action(); } }),
    directory: () => root.directories.get("adsync-simulator").directories.get(deviceId),
    fetches: () => fetches,
  };
}

class MemoryDirectory {
  files = new Map();
  directories = new Map();

  async getDirectoryHandle(name, { create } = {}) {
    if (create && !this.directories.has(name)) this.directories.set(name, new MemoryDirectory());
    return this.directories.get(name) ?? missing();
  }

  async getFileHandle(name, { create } = {}) {
    if (create && !this.files.has(name)) this.files.set(name, new MemoryFile(this, name));
    return this.files.get(name) ?? missing();
  }

  async removeEntry(name) {
    if (!this.files.delete(name)) missing();
  }
}

class MemoryFile {
  constructor(directory, name) {
    this.directory = directory;
    this.name = name;
    this.data = new File([], name);
  }

  async getFile() { return this.data; }

  async createWritable() {
    const contents = [];
    const stream = new WritableStream({
      write: chunk => { contents.push(chunk); },
      close: () => {
        if (this.failWrite) throw new DOMException("Simulated storage failure", "QuotaExceededError");
        this.data = new File(contents, this.name);
      },
    });
    stream.write = async chunk => {
      const writer = stream.getWriter();
      try { await writer.write(chunk); } finally { writer.releaseLock(); }
    };
    return stream;
  }

  async move(directory, name) {
    this.directory.files.delete(this.name);
    this.directory = directory;
    this.name = name;
    directory.files.set(name, this);
  }
}

function missing() {
  throw new DOMException("Missing file or directory", "NotFoundError");
}
