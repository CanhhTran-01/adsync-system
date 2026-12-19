const { app, BrowserWindow, dialog } = require("electron");
const { createWriteStream, mkdirSync } = require("node:fs");
const { join, resolve } = require("node:path");
const { backendUrl, ensureBackend } = require("./local-stack.cjs");

const home = resolve(process.env.ADSYNC_DESKTOP_HOME || app.getPath("userData"));
const logFile = join(home, "launcher.log");
const lifecycle = new AbortController();
let mainWindow;

function allowAppNavigation(window) {
  const isAppUrl = (url) => new URL(url).origin === backendUrl;
  window.webContents.on("will-navigate", (event, url) => {
    if (!isAppUrl(url)) event.preventDefault();
  });
  window.webContents.on("will-redirect", (event, url) => {
    if (!isAppUrl(url)) event.preventDefault();
  });
  window.webContents.setWindowOpenHandler(({ url }) => {
    if (!isAppUrl(url) || !new URL(url).pathname.startsWith("/simulator/")) return { action: "deny" };
    return { action: "allow", overrideBrowserWindowOptions: { autoHideMenuBar: true } };
  });
  window.webContents.on("did-create-window", allowAppNavigation);
}

async function launch() {
  const log = createWriteStream(logFile, { flags: "a" });
  log.on("error", (error) => console.error(error));
  log.write(`\n--- Adsync ${new Date().toISOString()} ---\n`);
  mainWindow = new BrowserWindow({
    title: "Adsync",
    width: 1440,
    height: 900,
    minWidth: 900,
    minHeight: 600,
    autoHideMenuBar: true,
    backgroundColor: "#f5f5ef",
    webPreferences: { contextIsolation: true, nodeIntegration: false, sandbox: true },
  });
  allowAppNavigation(mainWindow);
  await mainWindow.loadFile(join(__dirname, "startup.html"));

  try {
    await ensureBackend(process.resourcesPath, home, log, lifecycle.signal);
    if (!mainWindow.isDestroyed()) await mainWindow.loadURL(backendUrl);
  } catch (error) {
    log.write(`${error.stack ?? error.message}\n`);
    if (lifecycle.signal.aborted) return;
    await dialog.showMessageBox(mainWindow, {
      type: "error",
      title: "Adsync",
      message: "Không mở được Adsync",
      detail: `${error.message}\n\nNhật ký: ${logFile}`,
    });
    app.quit();
  }
}

// Mỗi phiên desktop chỉ khởi chạy một backend và chỉ dừng tiến trình Java do nó tạo.
mkdirSync(join(home, "browser"), { recursive: true });
app.setPath("userData", join(home, "browser"));
if (!app.requestSingleInstanceLock()) {
  app.quit();
} else {
  app.on("second-instance", () => {
    if (!mainWindow || mainWindow.isDestroyed()) return;
    if (mainWindow.isMinimized()) mainWindow.restore();
    mainWindow.focus();
  });
  app.on("before-quit", () => lifecycle.abort());
  app.on("window-all-closed", () => app.quit());
  app.whenReady().then(launch).catch((error) => {
    dialog.showErrorBox("Không mở được Adsync", error.message);
    app.quit();
  });
}
