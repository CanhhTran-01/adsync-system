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

test("videos start with sound and reuse audio settings for manual and scheduled playback", async context => {
  let blockAudiblePlayback = false;
  const display = { replaceChildren(element) { this.video = element; } };
  const events = { querySelector: () => null, prepend() {}, children: [] };
  const browser = {
    HTMLMediaElement: TestVideo,
    HTMLVideoElement: TestVideo,
    HTMLImageElement: class {},
    document: {
      getElementById: id => ({ "media-display": display, events }[id] ?? {}),
      createElement: tag => tag === "video" ? new TestVideo(blockAudiblePlayback) : { append() {} },
    },
  };
  Object.assign(globalThis, browser);
  context.after(() => {
    for (const name of Object.keys(browser)) delete globalThis[name];
  });

  const active = { cache: { readMedia: async () => new Blob(["abc"]) }, playbackEvents: { start: () => () => {} } };
  const media = {
    mediaType: "VIDEO", startAt: Date.now(), endAt: Date.now() + 60000,
    downloadUrl: "data:video/mp4,abc",
    checksumSha256: "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
  };
  const { signal } = new AbortController();
  await render(active, media, signal);
  const first = display.video;
  assert.deepEqual(first.attempts, [{ muted: false, volume: 1 }]);
  first.changeVolume(false, 0.4);

  await render(active, media, signal);
  assert.deepEqual(display.video.attempts, [{ muted: false, volume: 0.4 }]);
  first.changeVolume(true, 1);

  blockAudiblePlayback = true;
  await render(active, media, signal, "schedule");
  assert.deepEqual(display.video.attempts, [{ muted: false, volume: 0.4 }, { muted: true, volume: 0.4 }]);
  display.video.changeVolume(true, 0.6);

  blockAudiblePlayback = false;
  await render(active, media, signal, "schedule");
  assert.deepEqual(display.video.attempts, [{ muted: false, volume: 0.6 }]);
  display.video.changeVolume(true, 0.6);

  await render(active, media, signal);
  assert.deepEqual(display.video.attempts, [{ muted: true, volume: 0.6 }]);
});
