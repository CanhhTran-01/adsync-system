import assert from "node:assert/strict";
import { resolve } from "node:path";
import { after, test } from "node:test";
import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { createServer } from "vite";

// Kết xuất ngay lần đầu để phát hiện trường hợp lời bình bị giữ lại chờ bộ đếm thời gian.
const vite = await createServer({
  root: resolve(import.meta.dirname, ".."),
  configFile: false,
  server: { middlewareMode: true, hmr: false, watch: null },
  optimizeDeps: { noDiscovery: true },
});
after(() => vite.close());
const { AiReportSteps } = await vite.ssrLoadModule("/src/features/ai/AiReportSteps.tsx");
const { AiRequest } = await vite.ssrLoadModule("/src/features/ai/AiWorkbench.tsx");
const first = { id: "campaigns", title: "Chiến dịch", started: "Đang tìm", completed: "Đã tìm",
  status: "completed", explanation: "Đã khớp" };
const second = { id: "window", title: "Khung giờ", started: "Đang kiểm tra", completed: "Đã kiểm tra" };

test("displays the complete user message inline with its original line breaks", () => {
  const text = "Xếp lịch chiến dịch Rạp Phim và Quầy Vé hôm nay từ 22:54 đến 23:59.\nƯu tiên Rạp Phim.";
  for (const label of ["Yêu cầu lập lịch", "Ghi chú"]) {
    const html = renderToStaticMarkup(createElement(AiRequest, { label, text }));
    assert.ok(html.includes(`<strong>${label}</strong>`));
    assert.ok(html.includes(`<span class="ai-full-text">${text}</span>`));
    assert.doesNotMatch(html, /<button|aria-haspopup/);
  }
});

test("shows the first fragment immediately and waits for the next step to start", () => {
  const html = renderToStaticMarkup(createElement(AiReportSteps, { busy: true, steps: [first, second] }));
  assert.match(html, /Đã khớp/);
  assert.doesNotMatch(html, /Đang kiểm tra/);
});

test("renders consecutive steps in order during streaming and when reopening history", () => {
  const steps = [{ ...first, explanation: "Đã khớp 1/1 chiến dịch." },
    { ...second, status: "completed", explanation: "Bắt đầu 08:00" }];
  for (const busy of [true, false]) {
    const html = renderToStaticMarkup(createElement(AiReportSteps, { busy, steps }));
    assert.match(html, /Đã khớp 1\/1 chiến dịch\..*Bắt đầu 08:00/);
  }
});
