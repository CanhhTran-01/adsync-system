import assert from "node:assert/strict";
import test from "node:test";
import { openDeviceDirectory, writeAtomicFile } from "../shared/device-files.js";
import { PlaybackEventOutbox } from "../shared/playback-events.js";
import { MemoryDirectory } from "./test-device-files.js";

const deviceId = "79a14084-d3b2-4972-8165-c003f871df49";
const otherDeviceId = "d13b50bd-0ad3-4102-8be0-81182f8f8d0a";
const media = {
  mediaId: "2026a0a9-e6da-490f-99cf-00fed3037db4",
  campaignId: "e127b1bd-98e1-46ff-9720-8e355acb1d34",
  entryId: "c094f3cc-4b58-4da6-8504-ce1048cbc00f",
  downloadUrl: "http://127.0.0.1/media?signature=absent-from-journal",
};
const startedAt = "2026-12-16T07:00:00.000Z";

test("stores the attempt before upload and retries the same event until the whole batch is confirmed", async t => {
  const fixture = setup(t);
  const { outbox, dir, batches, notify } = await fixture.start("fixture-token", 2);
  fixture.respond(new TypeError("Offline"), confirmed(0, 0), confirmed(0, 1));
  const finish = outbox.start(media);
  await settle();

  const [file] = dir.files.values();
  const queued = await file.getFile();
  const pending = JSON.parse(await queued.text());
  assert.equal(pending.startedAt, startedAt);
  assert.equal(pending.result, undefined);
  assert.equal(batches.length, 0);
  t.mock.timers.tick(1000);
  finish("COMPLETED");
  finish("FAILED");
  await settle();
  await tick(t, 0);

  const [sent] = batches[0].events;
  assert.equal(sent.eventId, pending.eventId);
  assert.equal(sent.assignmentVersion, 2);
  assert.equal(sent.scheduleEntryId, media.entryId);
  assert.equal(sent.campaignId, media.campaignId);
  assert.equal(sent.endedAt, "2026-12-16T07:00:01.000Z");
  assert.equal(sent.result, "COMPLETED");
  const onDisk = await (await file.getFile()).text();
  assert.equal(onDisk.includes("signature"), false);
  assert.equal(onDisk.includes("fixture-token"), false);
  assert.equal(dir.files.size, 1);

  await tick(t, 3000);
  assert.deepEqual(batches[1].events, [sent]);
  assert.equal(dir.files.size, 1);
  outbox.requestSync(true);
  await tick(t, 0);
  assert.deepEqual(batches[2].events, [sent]);
  assert.equal(dir.files.size, 0);
  assert.ok(notify.includes("Đã đồng bộ 1 lượt phát."));
});

test("ends an unfinished event after restart and sends only files for the current device", async t => {
  const fixture = setup(t);
  const { dir, batches } = await fixture.start();
  const otherDir = await fixture.directory(otherDeviceId);
  const pending = draft();
  await save(dir, pending);
  await save(otherDir, { ...draft(), endedAt: startedAt, result: "COMPLETED" });
  fixture.respond(confirmed(1, 0));
  await tick(t, 0);

  assert.deepEqual(batches[0].events, [{ ...pending, endedAt: startedAt, result: "INTERRUPTED" }]);
  assert.equal(dir.files.size, 0);
  assert.equal(otherDir.files.size, 1);
});

test("skips a live attempt held by another tab and later sends its final result", async t => {
  const fixture = setup(t);
  const { dir, batches } = await fixture.start();
  const pending = draft();
  await save(dir, pending);
  const lock = `adsync-playback-event-${deviceId}-${pending.eventId}`;
  const ready = Promise.withResolvers();
  const active = fixture.locks.request(lock, {}, () => ready.promise);
  await tick(t, 0);
  assert.equal(batches.length, 0);
  assert.equal(dir.files.size, 1);

  const completed = { ...pending, endedAt: startedAt, result: "COMPLETED" };
  await save(dir, completed);
  ready.resolve();
  await active;
  fixture.respond(confirmed(1, 0));
  await tick(t, 5000);
  assert.deepEqual(batches[0].events, [completed]);
  assert.equal(dir.files.size, 0);
});

test("drains a recovered backlog in batches of at most 100 events", async t => {
  const fixture = setup(t);
  const { dir, batches } = await fixture.start();
  for (let index = 0; index < 102; index++) {
    await save(dir, { ...draft(), endedAt: startedAt, result: "COMPLETED" });
  }
  fixture.respond(confirmed(90, 10), confirmed(2, 0));
  await tick(t, 0);

  assert.deepEqual(batches.map(batch => batch.events.length), [100, 2]);
  assert.equal(new Set(batches.flatMap(batch => batch.events.map(event => event.eventId))).size, 102);
  assert.equal(dir.files.size, 0);
});

test("a rejected token leaves the original files for the next authenticated session", async t => {
  const fixture = setup(t);
  const { abort, dir, batches, outbox } = await fixture.start();
  const stored = { ...draft(), endedAt: startedAt, result: "FAILED" };
  await save(dir, stored);
  fixture.respond(new Response(null, { status: 401 }));
  await tick(t, 0);
  outbox.requestSync(true);
  await tick(t, 60000);
  assert.equal(batches.length, 1);
  assert.equal(dir.files.size, 1);

  abort.abort();
  fixture.respond(confirmed(1, 0));
  await fixture.start("new-fixture-token");
  await tick(t, 0);
  assert.deepEqual(batches[1].events, [stored]);
  assert.equal(batches[1].authorization, "Bearer new-fixture-token");
  assert.equal(dir.files.size, 0);
});

test("closing the session still persists the final local outcome without starting a new upload", async t => {
  const fixture = setup(t);
  const { abort, outbox, dir, batches } = await fixture.start();
  const finish = outbox.start(media);
  await settle();
  const [file] = dir.files.values();
  const pending = JSON.parse(await (await file.getFile()).text());
  abort.abort();
  t.mock.timers.tick(2500);
  finish("INTERRUPTED");
  await settle();
  await tick(t, 0);

  assert.deepEqual(JSON.parse(await (await file.getFile()).text()), {
    ...pending, endedAt: "2026-12-16T07:00:02.500Z", result: "INTERRUPTED",
  });
  assert.equal(batches.length, 0);
});

test("retries a temporary disk write failure without downgrading the known playback result", async t => {
  const fixture = setup(t);
  const { outbox, dir, batches } = await fixture.start();
  await tick(t, 0);
  const finish = outbox.start(media);
  await settle();
  const [file] = dir.files.values();
  const pending = JSON.parse(await (await file.getFile()).text());
  file.failWrite = true;
  finish("COMPLETED");
  await settle();
  outbox.requestSync();
  await tick(t, 0);
  assert.equal(batches.length, 0);

  file.failWrite = false;
  fixture.respond(confirmed(1, 0));
  await tick(t, 3000);
  outbox.requestSync(true);
  await tick(t, 0);
  assert.deepEqual(batches[0].events, [{ ...pending, endedAt: startedAt, result: "COMPLETED" }]);
  assert.equal(dir.files.size, 0);
});

function setup(t) {
  t.mock.timers.enable({ apis: ["Date", "setTimeout"], now: Date.parse(startedAt) });
  const root = new MemoryDirectory();
  const storage = { getDirectory: async () => root };
  const locks = new MemoryLocks();
  const outcomes = [];
  const batches = [];
  const notify = [];
  t.mock.method(globalThis, "fetch", async (url, options) => {
    assert.equal(url, `/api/v1/devices/${deviceId}/playback-events`);
    assert.equal(options.method, "POST");
    options.signal.throwIfAborted();
    const { events } = JSON.parse(options.body);
    batches.push({ events, authorization: options.headers.Authorization });
    const response = outcomes.shift();
    if (response instanceof Error) throw response;
    assert.ok(response);
    return response;
  });
  const directory = async id => (await openDeviceDirectory(storage, id))
    .getDirectoryHandle("playback-events", { create: true });
  return {
    async start(token = "fixture-token", assignmentVersion = 0) {
      const abort = new AbortController();
      t.after(() => abort.abort());
      const outbox = new PlaybackEventOutbox(deviceId, token, abort.signal, message => notify.push(message),
        { storage, locks, assignmentVersion });
      outbox.requestSync();
      return { outbox, abort, dir: await directory(deviceId), batches, notify };
    },
    directory, locks,
    respond: (...responses) => outcomes.push(...responses),
  };
}

function draft() {
  return { eventId: crypto.randomUUID(), mediaId: media.mediaId, startedAt };
}

async function save(directory, event) {
  const file = await directory.getFileHandle(`${event.eventId}.json`, { create: true });
  await writeAtomicFile(file, JSON.stringify(event));
}

function confirmed(inserted, duplicates) {
  return Response.json({ inserted, duplicates });
}

function settle() {
  return new Promise(resolve => setImmediate(resolve));
}

async function tick(t, milliseconds) {
  t.mock.timers.tick(milliseconds);
  await settle();
}

class MemoryLocks {
  #held = new Map();

  async request(name, options, action) {
    if (typeof options === "function") return this.request(name, {}, options);
    options.signal?.throwIfAborted();
    const existing = this.#held.get(name);
    if (existing) {
      if (options.ifAvailable) return action(null);
      await existing;
      return this.request(name, options, action);
    }

    const released = Promise.withResolvers();
    this.#held.set(name, released.promise);
    try {
      return await action({ name });
    } finally {
      this.#held.delete(name);
      released.resolve();
    }
  }
}
