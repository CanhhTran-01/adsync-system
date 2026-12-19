const { execFile, spawn } = require("node:child_process");
const { access, constants, copyFile, cp, mkdir, readFile } = require("node:fs/promises");
const { join } = require("node:path");
const { setTimeout: delay } = require("node:timers/promises");
const { parseEnv, promisify } = require("node:util");

const backendUrl = "http://127.0.0.1:8083";
const appMarker = 'name="application-name" content="Adsync"';
const execFileAsync = promisify(execFile);

async function checkBackend() {
  try {
    const response = await fetch(`${backendUrl}/index.html`, {
      redirect: "manual",
      signal: AbortSignal.timeout(2000),
    });
    return response.ok && (await response.text()).includes(appMarker) ? "ready" : "occupied";
  } catch (error) {
    return error.cause?.code === "ECONNREFUSED" ? "absent" : "occupied";
  }
}

async function readSettings(home, deployment) {
  const envFile = join(home, ".env");
  try {
    return parseEnv(await readFile(envFile, "utf8"));
  } catch (error) {
    if (error.code !== "ENOENT") throw error;
    await copyFile(join(deployment, ".env.example"), envFile, constants.COPYFILE_EXCL);
    throw new Error(`Đã tạo tệp cấu hình tại ${envFile}. Điền thông tin theo README hoặc dùng .env đã cấu hình, rồi mở lại Adsync.`);
  }
}

function startProcess(command, args, home, log) {
  const child = spawn(command, args, { cwd: home, windowsHide: true, stdio: ["ignore", "pipe", "pipe"] });
  child.stdout.pipe(log, { end: false });
  child.stderr.pipe(log, { end: false });
  return child;
}

function runCommand(command, args, home, log, signal, timeout) {
  return new Promise((resolve, reject) => {
    const operation = AbortSignal.any([signal, AbortSignal.timeout(timeout)]);
    operation.throwIfAborted();
    const child = startProcess(command, args, home, log);
    const abort = () => {
      child.kill();
      reject(operation.reason);
    };
    operation.addEventListener("abort", abort, { once: true });
    child.once("error", reject);
    child.once("close", (code) => {
      operation.removeEventListener("abort", abort);
      if (code === 0) resolve();
      else reject(new Error(`${command} ${args[0]} kết thúc với mã ${code}.`));
    });
  });
}

async function startDocker(run) {
  try {
    await run("docker", ["info", "--format", "{{.ServerVersion}}"], 10000);
  } catch (error) {
    if (error.code === "ENOENT") throw new Error("Cần cài Docker Desktop và thêm lệnh docker vào PATH.");
    try {
      await run("docker", ["desktop", "start", "--timeout", "120"], 125000);
    } catch {
      throw new Error("Không khởi động được Docker Desktop. Hãy mở Docker Desktop, đợi Docker sẵn sàng rồi mở lại Adsync.");
    }
  }
}

function composeArguments(home, deployment, settings) {
  // Giữ tên dự án Compose của repo để dùng lại các volume trên máy demo.
  const project = process.env.COMPOSE_PROJECT_NAME || settings.COMPOSE_PROJECT_NAME || "adsync-system";
  const args = [
    "compose", "--project-name", project, "--env-file", join(home, ".env"),
    "-f", join(deployment, "compose.yaml"),
  ];
  const provisioning = process.env.ADSYNC_MQTT_PROVISIONING_ENABLED ?? settings.ADSYNC_MQTT_PROVISIONING_ENABLED;
  if (provisioning?.toLowerCase() === "true") {
    args.push("-f", join(deployment, "compose.mqtt-dynamic.yaml"));
  }
  return [...args, "up", "-d", "--wait"];
}

async function findJava(home, signal) {
  try {
    const { stderr } = await execFileAsync("java", ["-XshowSettings:properties", "-version"], {
      cwd: home, windowsHide: true, timeout: 10000, signal,
    });
    const javaHome = stderr.match(/^\s*java\.home\s*=\s*(.+)$/m)?.[1].trim();
    const version = Number(stderr.match(/^\s*java\.specification\.version\s*=\s*(\d+)$/m)?.[1]);
    if (!javaHome || !(version >= 21)) throw new Error("Java 21+ is required");

    // Gọi trực tiếp JVM để dừng đúng tiến trình Spring Boot khi đóng app.
    const executable = join(javaHome, "bin", "java.exe");
    await access(executable);
    return executable;
  } catch (error) {
    signal.throwIfAborted();
    throw new Error("Cần cài Java 21 hoặc mới hơn và thêm lệnh java vào PATH.", { cause: error });
  }
}

async function startBackend(java, resources, home, log, signal) {
  const jar = join(resources, "adsync-desktop-backend.jar");
  const child = startProcess(java, ["-jar", jar, "--server.address=127.0.0.1", "--server.port=8083"], home, log);
  let failure;
  child.once("error", (error) => { failure = error; });
  child.once("exit", (code) => { failure = new Error(`Spring Boot kết thúc với mã ${code}.`); });
  signal.addEventListener("abort", () => child.kill(), { once: true });

  const deadline = Date.now() + 120000;
  while (Date.now() < deadline) {
    signal.throwIfAborted();
    if (failure) throw failure;
    if (await checkBackend() === "ready") return;
    await delay(1000, undefined, { signal });
  }
  throw new Error("Spring Boot chưa sẵn sàng sau hai phút. Kiểm tra nhật ký khởi động.");
}

async function ensureBackend(resources, home, log, signal) {
  const state = await checkBackend();
  if (state === "ready") return;
  if (state === "occupied") {
    throw new Error("Cổng 8083 đang được sử dụng. Hãy dừng ứng dụng đang dùng cổng hoặc bản Spring Boot cũ rồi mở lại Adsync.");
  }

  const deployment = join(home, "deployment");
  await mkdir(deployment, { recursive: true });
  await cp(join(resources, "deployment"), deployment, { recursive: true });
  const settings = await readSettings(home, deployment);
  const java = await findJava(home, signal);
  const run = (command, args, timeout) => runCommand(command, args, home, log, signal, timeout);
  await startDocker(run);
  try {
    await run("docker", composeArguments(home, deployment, settings), 15 * 60 * 1000);
  } catch {
    throw new Error("Docker Compose chưa khởi động được PostgreSQL, MinIO hoặc Mosquitto. Kiểm tra .env và nhật ký khởi động.");
  }
  signal.throwIfAborted();
  await startBackend(java, resources, home, log, signal);
}

module.exports = { backendUrl, ensureBackend };
