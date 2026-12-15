const path = "/api/v1/device/mqtt-config";
const uuidPattern = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/;

export async function waitForMqttConfiguration(token, signal, onWaiting, retryDelay = 4000) {
  while (!signal.aborted) {
    const response = await fetchConfiguration(token, signal);
    if (response.status !== 409) return readConfiguration(response);
    await response.body?.cancel();
    onWaiting();
    await delay(retryDelay, signal);
  }
  signal.throwIfAborted();
}

async function fetchConfiguration(token, signal) {
  try {
    return await fetch(path, {
      headers: { Authorization: `Bearer ${token}` },
      credentials: "omit",
      cache: "no-store",
      signal,
    });
  } catch (error) {
    signal.throwIfAborted();
    throw new Error("Không gọi được AdSync. Kiểm tra kết nối rồi thử lại.", { cause: error });
  }
}

async function readConfiguration(response) {
  const content = await response.json().catch(() => null);
  if (response.status === 401) {
    throw Object.assign(new Error("Token thiết bị không hợp lệ. Kiểm tra lại token do quản trị viên cấp."), { status: 401 });
  }
  if (!response.ok) throw new Error("AdSync chưa trả được cấu hình MQTT. Hãy thử lại.");
  if (typeof content?.deviceId !== "string" || !uuidPattern.test(content.deviceId)
      || typeof content.username !== "string" || !content.username
      || typeof content.password !== "string" || !content.password) {
    throw new Error("Cấu hình MQTT trả về không hợp lệ.");
  }
  return content;
}

function delay(milliseconds, signal) {
  signal.throwIfAborted();
  return new Promise((resolve, reject) => {
    const timer = setTimeout(() => {
      signal.removeEventListener("abort", abort);
      resolve();
    }, milliseconds);
    function abort() {
      clearTimeout(timer);
      reject(signal.reason);
    }
    signal.addEventListener("abort", abort, { once: true });
  });
}
