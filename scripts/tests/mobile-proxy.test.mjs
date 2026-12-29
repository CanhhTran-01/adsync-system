import test from "node:test";
import assert from "node:assert/strict";
import { mobileProxy } from "../mobile-proxy.mjs";

const originals = "/adsync-media/originals/";

test("Web và điện thoại dùng chung API, MQTT chỉ nhận đúng đường dẫn", () => {
  const proxy = mobileProxy({});
  assert.equal(proxy["/api/"], "http://127.0.0.1:8083");
  const key = Object.keys(proxy).find((key) => key.startsWith("^"));
  assert.ok(new RegExp(key).test("/mqtt"));
  assert.ok(!new RegExp(key).test("/mqtt-other"));
  assert.equal(proxy[key].target, "ws://127.0.0.1:9002");
  assert.equal(proxy[key].ws, true);
});

test("dùng cổng Docker tuỳ chỉnh và từ chối cổng không hợp lệ", () => {
  const proxy = mobileProxy({ MQTT_WS_PORT: "19002", MINIO_API_PORT: "19000" });
  assert.equal(Object.values(proxy).find((p) => p.ws).target, "ws://127.0.0.1:19002");
  assert.equal(proxy[originals].target, "http://127.0.0.1:19000");
  assert.throws(() => mobileProxy({ MINIO_API_PORT: 65536 }));
  assert.throws(() => mobileProxy({ MQTT_WS_PORT: "bad" }));
});

test("chỉ chuyển yêu cầu GET bản gốc có chữ ký đến MinIO", () => {
  const { bypass } = mobileProxy({})[originals];
  const url = originals + "a.jpg?X-Amz-Signature=abc";
  assert.equal(bypass({ method: "GET", url }), undefined);
  assert.equal(bypass({ method: "POST", url }), false);
  assert.equal(bypass({ method: "GET", url: originals + "a.jpg" }), false);
  assert.equal(bypass({ method: "GET", url: originals + "../admin?X-Amz-Signature=abc" }), false);
});
