import { readFileSync } from "node:fs";
import { parseEnv } from "node:util";

// Chỉ đọc cổng trên máy chạy Docker. Không đưa cấu hình .env vào mã ứng dụng.
export function mobileProxy(settings = parseEnv(readFileSync(new URL("../.env", import.meta.url), "utf8"))) {
  const port = (key, fallback) => {
    const value = Number(settings[key] || fallback);
    if (!Number.isInteger(value) || value < 1 || value > 65535) throw new Error("Cổng không hợp lệ: " + key);
    return value;
  };
  return {
    "/api/": "http://127.0.0.1:8083",
    "^/mqtt(?:\\?|$)": { target: "ws://127.0.0.1:" + port("MQTT_WS_PORT", 9002), ws: true },
    "/adsync-media/originals/": {
      target: "http://127.0.0.1:" + port("MINIO_API_PORT", 9000),
      changeOrigin: true,
      // MinIO vẫn kiểm tra chữ ký và hạn sử dụng. Chỉ cho tải bản gốc qua URL đã ký.
      bypass(req) {
        const url = new URL(req.url, "http://localhost");
        if (req.method !== "GET" || !url.pathname.startsWith("/adsync-media/originals/") ||
            !url.searchParams.has("X-Amz-Signature")) return false;
      },
    },
  };
}
