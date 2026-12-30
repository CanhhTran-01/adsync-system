import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { setImmediate } from "node:timers/promises";
import test from "node:test";
import { openMjpeg } from "../shared/mjpeg.js";

const signal = new AbortController().signal;
const now = 10000;

function video(fps, count = 3) {
  const frames = [];
  for (let i = 0; i < count; i++) {
    frames.push(0xff, 0xd8);
    if (!i && fps) frames.push(0xff, 0xfe, 0, 15, ...Buffer.from("ADSYNC-FPS=" + fps));
    frames.push(i, 0xff, 0xd9);
  }
  return new Blob([Uint8Array.from(frames)]);
}

async function browser(t) {
  // Mỗi tab có phiên phát và bộ hẹn giờ riêng, không dùng lại nội dung của ca trước.
  const { render } = await import("../shared/player.js?case=" + encodeURIComponent(t.name));
  t.mock.timers.enable({ apis: ["Date", "setTimeout"], now });
  const display = { replaceChildren(element) { this.element = element; } };
  const events = { querySelector: () => null, prepend() {}, children: [] };
  const drawn = [];
  const closed = [];
  class Canvas extends EventTarget {
    setAttribute() {}
    getContext() { return { drawImage: bitmap => drawn.push(bitmap.index) }; }
  }
  const globals = {
    HTMLMediaElement: class {},
    HTMLImageElement: class {},
    document: {
      getElementById: id => ({ "media-display": display, events }[id] ?? {}),
      createElement: tag => tag === "canvas" ? new Canvas() : { append() {} },
    },
    async createImageBitmap(frame) {
      assert.equal(frame.type, "image/jpeg");
      const index = new Uint8Array(await frame.arrayBuffer()).at(-3);
      return { index, width: 160, height: 128, close: () => closed.push(index) };
    },
  };
  Object.assign(globalThis, globals);
  t.after(() => {
    for (const key of Object.keys(globals)) delete globalThis[key];
  });
  const results = [];
  const active = {
    cache: { readMedia: async () => video("30", 6) },
    playbackEvents: { start: () => {
      const index = results.push("PLAYING") - 1;
      return result => {
        assert.equal(results[index], "PLAYING");
        results[index] = result;
      };
    } },
  };
  const media = { mediaType: "VIDEO", startAt: now, endAt: now + 1000 };
  return { active, media, drawn, closed, display, results, render };
}

test("distinguishes MP4 from raw MJPEG and rejects malformed tags and incomplete videos", async () => {
  assert.equal(await openMjpeg(new Blob(["....ftypisom"]), signal), null);
  for (const blob of [video("00"), video("61"), video("3a"), video("30", 1), video().slice(0, -1)]) {
    await assert.rejects(openMjpeg(blob, signal), { code: "INVALID_MEDIA" });
  }
  await assert.rejects(openMjpeg(video(), AbortSignal.abort()), { name: "AbortError" });
});

test("finds frame markers split across chunks and uses 10 fps without a tag", async t => {
  const { drawn } = await browser(t);
  const blob = video();
  const bytes = new Uint8Array(await blob.arrayBuffer());
  blob.stream = async function* () { for (const byte of bytes) yield [byte]; };
  const player = await openMjpeg(blob, signal);
  await player.play();
  t.mock.timers.tick(99);
  await setImmediate();
  assert.deepEqual(drawn, [0]);
  t.mock.timers.tick(1);
  await setImmediate();
  assert.deepEqual(drawn, [0, 1]);
  player.stop();
});

test("seeks into untyped cached video, skips late frames and finishes a scheduled slot once", async t => {
  const { active, media, drawn, closed, display, results, render } = await browser(t);
  t.mock.method(globalThis, "fetch", () => assert.fail("Playback must stay offline"));
  await render(active, { ...media, startAt: now - 67 }, signal, "schedule");
  assert.equal(display.element.width, 160);
  assert.equal(display.element.height, 128);
  assert.deepEqual(drawn, [2]);
  t.mock.timers.tick(100);
  await setImmediate();
  assert.deepEqual(drawn, [2, 5]);
  assert.deepEqual(closed, drawn);
  t.mock.timers.tick(33);
  await setImmediate();
  t.mock.timers.tick(1000);
  await setImmediate();
  assert.deepEqual(results, ["COMPLETED"]);
  assert.deepEqual(drawn, [2, 5]);
});

test("plays tagged rates at the ESP32 frame boundaries", async t => {
  const { drawn } = await browser(t);
  for (const fps of ["01", "24", "30", "60"]) {
    const player = await openMjpeg(video(fps), signal);
    await player.play();
    t.mock.timers.tick(Math.round(1000 / Number(fps)));
    await setImmediate();
    player.stop();
  }
  assert.deepEqual(drawn, [0, 1, 0, 1, 0, 1, 0, 1]);
});

test("repeats a verified manual video without fetching again and yields to a schedule", async t => {
  const { active, media, drawn, results, render } = await browser(t);
  const clip = video("10", 2);
  const checksumSha256 = createHash("sha256").update(await clip.bytes()).digest("hex");
  const fetch = t.mock.method(globalThis, "fetch", async () => new Response(clip));
  await render(active, { ...media, downloadUrl: "http://localhost/clip", checksumSha256 }, signal);
  t.mock.timers.tick(200);
  await setImmediate();
  assert.equal(fetch.mock.callCount(), 1);
  assert.deepEqual(results, ["COMPLETED", "PLAYING"]);
  await render(active, { ...media, startAt: Date.now() }, signal, "schedule");
  t.mock.timers.tick(100);
  await setImmediate();
  assert.deepEqual(drawn, [0, 0, 0, 3]);
  assert.deepEqual(results, ["COMPLETED", "INTERRUPTED", "PLAYING"]);
});

test("stopping during an asynchronous decode closes its bitmap without painting stale pixels", async t => {
  const { drawn, closed } = await browser(t);
  const player = await openMjpeg(video(), signal);
  await player.play();
  t.mock.timers.tick(100);
  player.stop();
  await setImmediate();
  assert.deepEqual(drawn, [0]);
  assert.deepEqual(closed, [0, 1]);
});

test("decoding failures are recorded once and never counted as completed", async t => {
  const { active, media, results, render } = await browser(t);
  await render(active, media, signal, "schedule");
  globalThis.createImageBitmap = async () => { throw new Error("Bad frame"); };
  t.mock.timers.tick(34);
  await setImmediate();
  await assert.rejects(render(active, media, signal, "schedule"), /Bad frame/);
  assert.deepEqual(results, ["FAILED", "FAILED"]);
});
