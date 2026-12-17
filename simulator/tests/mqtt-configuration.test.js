import assert from "node:assert/strict";
import test from "node:test";
import { readDeviceAssignment, waitForMqttConfiguration } from "../shared/mqtt-configuration.js";

const config = { deviceId: "2d7b03dd-048a-4413-9fe1-119fea466674", username: "device", password: "test-password" };

test("reads the current assignment even while the device is unassigned", async t => {
  const assignment = { assignmentVersion: 1, assigned: false };
  t.mock.method(globalThis, "fetch", async (url, options) => {
    assert.equal(url, "/api/v1/device/assignment");
    assert.equal(options.headers.Authorization, "Bearer test-token");
    assert.equal(options.cache, "no-store");
    return Response.json(assignment);
  });

  assert.deepEqual(await readDeviceAssignment("test-token", new AbortController().signal), assignment);
});

test("waits on 409 and uses the bearer token without caching the response", async (context) => {
  let requests = 0;
  let waits = 0;
  const { signal } = new AbortController();
  context.mock.method(globalThis, "fetch", async (url, options) => {
    assert.equal(url, "/api/v1/device/mqtt-config");
    assert.equal(options.headers.Authorization, "Bearer test-token");
    assert.equal(options.cache, "no-store");
    assert.equal(options.credentials, "omit");
    assert.equal(options.signal.aborted, false);
    return ++requests === 1 ? new Response(null, { status: 409 }) : Response.json(config);
  });

  assert.deepEqual(await waitForMqttConfiguration("test-token", signal, () => waits++, { retryDelay: 0 }), config);
  assert.equal(waits, 1);
  assert.equal(requests, 2);
});

test("rejects an unauthorized token without retrying", async (context) => {
  const fetch = context.mock.method(globalThis, "fetch", async () => new Response(null, { status: 401 }));
  const { signal } = new AbortController();

  await assert.rejects(waitForMqttConfiguration("wrong", signal, assert.fail), { status: 401 });
  assert.equal(fetch.mock.callCount(), 1);
});

test("canceling during the wait prevents the next request", async (context) => {
  const fetch = context.mock.method(globalThis, "fetch", async () => new Response(null, { status: 409 }));
  const pending = new AbortController();
  let waiting;
  const notified = new Promise((resolve) => { waiting = resolve; });
  const result = waitForMqttConfiguration("test-token", pending.signal, waiting);
  await notified;
  pending.abort();

  await assert.rejects(result, { name: "AbortError" });
  assert.equal(fetch.mock.callCount(), 1);
});

test("stops waiting when provisioning remains unavailable", async (context) => {
  const fetch = context.mock.method(globalThis, "fetch", async () => new Response(null, { status: 409 }));
  const { signal } = new AbortController();

  await assert.rejects(waitForMqttConfiguration("test-token", signal, () => {}, {
    retryDelay: 1000,
    timeout: 50,
  }), /Hết thời gian chờ cấu hình MQTT/);
  assert.equal(fetch.mock.callCount(), 1);
  assert.equal(signal.aborted, false);
});

test("aborts an HTTP request that has not responded by the deadline", async (context) => {
  let requestSignal;
  context.mock.method(globalThis, "fetch", async (_url, { signal }) => {
    requestSignal = signal;
    await new Promise((resolve, reject) => {
      const timer = setTimeout(resolve, 1000);
      signal.addEventListener("abort", () => {
        clearTimeout(timer);
        reject(signal.reason);
      }, { once: true });
    });
    return Response.json(config);
  });
  const { signal } = new AbortController();

  await assert.rejects(waitForMqttConfiguration("test-token", signal, assert.fail, { timeout: 50 }),
    /Hết thời gian chờ cấu hình MQTT/);
  assert.equal(requestSignal.aborted, true);
});
