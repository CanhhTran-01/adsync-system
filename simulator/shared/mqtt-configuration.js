const configurationPath = "/api/v1/device/mqtt-config";
const assignmentPath = "/api/v1/device/assignment";
const uuidPattern = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/;

export async function waitForMqttConfiguration(token, signal, onWaiting, { retryDelay = 4000, timeout = 120000 } = {}) {
  const deadline = AbortSignal.timeout(timeout);
  const waiting = AbortSignal.any([signal, deadline]);
  try {
    while (!waiting.aborted) {
      const response = await fetchDevice(configurationPath, token, waiting);
      if (response.status !== 409) return await readConfiguration(response);
      await response.body?.cancel();
      onWaiting();
      await delay(retryDelay, waiting);
    }
    waiting.throwIfAborted();
  } catch (error) {
    signal.throwIfAborted();
    if (deadline.aborted) {
      throw new Error("Hết thời gian chờ cấu hình MQTT. Kiểm tra thiết bị đã được gán và xem trạng thái cấp tài khoản MQTT trong AdSync, rồi bấm Kết nối.");
    }
    throw error;
  }
}

export async function readDeviceAssignment(token, signal) {
  const response = await fetchDevice(assignmentPath, token, AbortSignal.any([signal, AbortSignal.timeout(4000)]));
  requireValidToken(response);
  const assignment = await response.json().catch(() => null);
  if (!response.ok || typeof assignment?.assigned !== "boolean"
      || !Number.isSafeInteger(assignment.assignmentVersion) || assignment.assignmentVersion < 0) {
    throw new Error("Không đọc được trạng thái gán thiết bị từ AdSync.");
  }
  return assignment;
}

async function fetchDevice(path, token, signal) {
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
  requireValidToken(response);
  const content = await response.json().catch(() => null);
  if (!response.ok) throw new Error("AdSync chưa trả được cấu hình MQTT. Hãy thử lại.");
  if (typeof content?.deviceId !== "string" || !uuidPattern.test(content.deviceId)
      || typeof content.username !== "string" || !content.username
      || typeof content.password !== "string" || !content.password) {
    throw new Error("Cấu hình MQTT trả về không hợp lệ.");
  }
  return content;
}

function requireValidToken(response) {
  if (response.status === 401) {
    throw Object.assign(new Error("Token thiết bị không hợp lệ. Kiểm tra lại token do quản trị viên cấp."), { status: 401 });
  }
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
