import assert from "node:assert/strict";
import test from "node:test";
import { parseCommand, PlaybackError, PlaybackQueue, verifyChecksum } from "../shared/player.js";

const deviceId = "2d7b03dd-048a-4413-9fe1-119fea466674";
const otherDeviceId = "34a4b273-adca-4391-86b4-a6c0c171caca";
const commandId = "d7d5581a-835d-4014-a5c0-ec20fb1c44bc";

function play(overrides = {}) {
  return {
    commandId, deviceId, type: "PLAY", expiresAt: new Date(Date.now() + 30000).toISOString(),
    payload: {
      mediaId: "f50cb936-986e-481b-b138-fa834d961359", downloadUrl: "http://localhost/video",
      mediaType: "VIDEO", checksumSha256: "0".repeat(64),
    },
    ...overrides,
  };
}

test("accepts only a valid command ID for the connected device", () => {
  const command = play();
  assert.deepEqual(parseCommand(JSON.stringify(command), deviceId), command);
  assert.equal(parseCommand(JSON.stringify(command), otherDeviceId), null);
  assert.equal(parseCommand("not JSON", deviceId), null);
  assert.equal(parseCommand(JSON.stringify(play({ commandId: "wrong" })), deviceId), null);
});

test("duplicate delivery returns the same ACK and starts playback once", async () => {
  let starts = 0;
  const results = new Map();
  const render = () => { starts++; };
  const controller = new AbortController();
  const queue = new PlaybackQueue(deviceId, render, controller.signal, results);
  const command = play();
  const [first, duplicate] = await Promise.all([queue.accept(command), queue.accept(command)]);
  const reopened = new PlaybackQueue(deviceId, render, controller.signal, results);
  assert.equal(first.status, "SUCCEEDED");
  assert.deepEqual(duplicate, first);
  assert.deepEqual(await reopened.accept(command), first);
  assert.equal(starts, 1);
});

test("rejects expired commands and commands that do not describe playable media", async () => {
  const queue = new PlaybackQueue(deviceId, () => assert.fail("Unexpected playback"),
    new AbortController().signal);
  const expired = await queue.accept(play({ expiresAt: new Date(0).toISOString() }));
  assert.equal(expired.status, "EXPIRED");
  assert.equal((await queue.accept(play({ type: "PUBLISH_SCHEDULE" }))).status, "REJECTED");
});

test("reports a checksum mismatch as a failed ACK", async () => {
  const blob = new Blob(["abc"]);
  await verifyChecksum(blob, "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
  const queue = new PlaybackQueue(deviceId, media => verifyChecksum(blob, media.checksumSha256),
    new AbortController().signal);
  const result = await queue.accept(play());
  assert.equal(result.status, "FAILED");
  assert.equal(result.errorCode, "CHECKSUM_MISMATCH");
});

test("disconnect cancels in-flight work without caching a result", async () => {
  const controller = new AbortController();
  const results = new Map();
  const queue = new PlaybackQueue(deviceId, () => {
    controller.abort();
    throw new PlaybackError("DOWNLOAD_FAILED", "Cancelled");
  }, controller.signal, results);
  assert.equal(await queue.accept(play()), null);
  assert.equal(results.size, 0);
});
