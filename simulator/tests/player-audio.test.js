import assert from "node:assert/strict";
import test from "node:test";
import { render } from "../shared/player.js";

class TestVideo extends EventTarget {
  muted = false;
  volume = 1;
  attempts = [];

  constructor(blockAudiblePlayback) {
    super();
    this.blockAudiblePlayback = blockAudiblePlayback;
  }

  async play() {
    this.attempts.push({ muted: this.muted, volume: this.volume });
    if (this.blockAudiblePlayback && !this.muted) throw new DOMException("Autoplay", "NotAllowedError");
  }

  changeVolume(muted, volume) {
    this.muted = muted;
    this.volume = volume;
    this.dispatchEvent(new Event("volumechange"));
  }

  pause() {}
  removeAttribute() {}
  load() {}
}

function setupPlayer(context) {
  const display = { replaceChildren(element) { this.video = element; } };
  const events = { querySelector: () => null, prepend() {}, children: [] };
  const browser = {
    HTMLMediaElement: TestVideo,
    HTMLVideoElement: TestVideo,
    HTMLImageElement: class extends EventTarget { async decode() {} removeAttribute() {} },
    document: {
      getElementById: id => ({ "media-display": display, events }[id] ?? {}),
      createElement(tag) {
        if (tag === "video") return new TestVideo(display.blockAudiblePlayback);
        if (tag === "img") return new HTMLImageElement();
        return { append() {} };
      },
    },
  };
  Object.assign(globalThis, browser);
  context.after(() => {
    for (const name of Object.keys(browser)) delete globalThis[name];
  });

  const results = [];
  const active = {
    cache: { readMedia: async () => new Blob(["abc"]) },
    playbackEvents: { start() {
      const index = results.push("PLAYING") - 1;
      return result => {
        assert.equal(results[index], "PLAYING");
        results[index] = result;
      };
    } },
  };
  const media = {
    mediaType: "VIDEO", startAt: Date.now(), endAt: Date.now() + 60000,
    downloadUrl: "data:video/mp4,abc",
    checksumSha256: "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
  };
  const { signal } = new AbortController();
  return { display, results, active, media, signal };
}

test("videos start with sound and reuse audio settings for manual and scheduled playback", async context => {
  const { display, active, media, signal } = setupPlayer(context);
  await render(active, media, signal);
  const first = display.video;
  assert.deepEqual(first.attempts, [{ muted: false, volume: 1 }]);
  first.changeVolume(false, 0.4);

  await render(active, media, signal);
  assert.deepEqual(display.video.attempts, [{ muted: false, volume: 0.4 }]);
  first.changeVolume(true, 1);

  display.blockAudiblePlayback = true;
  await render(active, media, signal, "schedule");
  assert.deepEqual(display.video.attempts, [{ muted: false, volume: 0.4 }, { muted: true, volume: 0.4 }]);
  display.video.changeVolume(true, 0.6);

  display.blockAudiblePlayback = false;
  await render(active, media, signal, "schedule");
  assert.deepEqual(display.video.attempts, [{ muted: false, volume: 0.6 }]);
  display.video.changeVolume(true, 0.6);

  await render(active, media, signal);
  assert.deepEqual(display.video.attempts, [{ muted: true, volume: 0.6 }]);
});

test("manual video replays the same download and records each pass until the scheduled slot", async context => {
  const { display, results, active, media, signal } = setupPlayer(context);
  const fetch = context.mock.method(globalThis, "fetch");
  await render(active, media, signal);
  const manual = display.video;
  manual.changeVolume(true, 0.3);
  for (let i = 0; i < 2; i++) {
    manual.currentTime = 15;
    manual.dispatchEvent(new Event("ended"));
    assert.equal(manual.currentTime, 0);
  }
  assert.equal(fetch.mock.callCount(), 1);
  assert.equal(display.video, manual);
  assert.equal(manual.attempts.length, 3);
  assert.deepEqual(manual.attempts.at(-1), { muted: true, volume: 0.3 });
  assert.deepEqual(results, ["COMPLETED", "COMPLETED", "PLAYING"]);

  await render(active, media, signal, "schedule");
  manual.dispatchEvent(new Event("ended"));
  display.video.dispatchEvent(new Event("ended"));
  assert.equal(manual.attempts.length, 3);
  assert.equal(display.video.attempts.length, 1);
  assert.deepEqual(results, ["COMPLETED", "COMPLETED", "INTERRUPTED", "COMPLETED"]);
});

test("a new image replaces the loop and stays displayed until the next command", async context => {
  const { display, results, active, media, signal } = setupPlayer(context);
  await render(active, media, signal);
  const video = display.video;
  video.dispatchEvent(new Event("ended"));
  await render(active, { ...media, mediaType: "IMAGE" }, signal);
  video.dispatchEvent(new Event("ended"));
  assert.equal(video.attempts.length, 2);
  assert.deepEqual(results, ["COMPLETED", "INTERRUPTED", "PLAYING"]);
  await render(active, media, signal);
  assert.deepEqual(results, ["COMPLETED", "INTERRUPTED", "COMPLETED", "PLAYING"]);
});

test("failed replay stops without repeating or double counting a failed pass", async context => {
  const { display, results, active, media, signal } = setupPlayer(context);
  await render(active, media, signal);
  const video = display.video;
  video.changeVolume(false, 1);
  video.blockAudiblePlayback = true;
  video.dispatchEvent(new Event("ended"));
  await Promise.resolve();
  assert.deepEqual(results, ["COMPLETED", "FAILED"]);
  video.dispatchEvent(new Event("error"));
  video.dispatchEvent(new Event("ended"));
  assert.equal(video.attempts.length, 2);
  await render(active, media, signal);
  assert.deepEqual(results, ["COMPLETED", "FAILED", "PLAYING"]);
});
