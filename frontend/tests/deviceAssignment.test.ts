import assert from "node:assert/strict";
import { test } from "node:test";
import { fileURLToPath } from "node:url";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { runnerImport } from "vite";
import type { Device } from "../src/features/devices/api";

const listPath = fileURLToPath(new URL("../src/features/devices/DeviceList.tsx", import.meta.url));
const { module: { DeviceList } } = await runnerImport<typeof import("../src/features/devices/DeviceList")>(
  listPath, { configFile: false },
);
const device: Device = {
  deviceId: "screen-id", deviceCode: "screen-01", name: "Sảnh chính", status: "ONLINE",
  operatorUserId: "user-id", operatorDisplayName: "Nguyễn Minh An", assignmentVersion: 1, lastSeenAt: null,
};

function renderList(item: Device, isAdmin = true) {
  return renderToStaticMarkup(createElement(DeviceList, { items: [item], isAdmin, onAction() {} }));
}

test("shows the assigned operator and release action only to administrators", () => {
  const admin = renderList(device);
  assert.match(admin, /Người được gán/);
  assert.match(admin, /Nguyễn Minh An/);
  assert.match(admin, /Bỏ gán/);
  assert.doesNotMatch(admin, /user-id/);
  assert.doesNotMatch(renderList(device, false), /Người được gán|Nguyễn Minh An|Bỏ gán/);
});

test("uses the assignment ID even if the name is missing or stale", () => {
  const unnamed = renderList({ ...device, operatorDisplayName: undefined });
  assert.match(unnamed, /Đã gán/);
  assert.match(unnamed, /Bỏ gán/);
  const unassigned = renderList({ ...device, operatorUserId: null });
  assert.match(unassigned, /Chưa gán/);
  assert.match(unassigned, /Gán thiết bị/);
  assert.doesNotMatch(unassigned, /Nguyễn Minh An|Bỏ gán/);
});
