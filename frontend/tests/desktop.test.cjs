const assert = require("node:assert/strict");
const { mkdir, mkdtempDisposable, readFile, writeFile } = require("node:fs/promises");
const { tmpdir } = require("node:os");
const { join } = require("node:path");
const { test } = require("node:test");
const { ensureBackend } = require("../desktop/local-stack.cjs");

test("uses the existing backend when it serves the packaged app", async (context) => {
  const probe = context.mock.method(globalThis, "fetch", async () => {
    return new Response('<meta name="application-name" content="Adsync" />');
  });

  await ensureBackend(undefined, undefined, undefined, new AbortController().signal);

  assert.equal(probe.mock.callCount(), 1);
});

test("reports a port conflict before attempting to start any service", async (context) => {
  context.mock.method(globalThis, "fetch", async () => new Response("Another server"));

  await assert.rejects(
    ensureBackend(undefined, undefined, undefined, new AbortController().signal),
    /Cổng 8083 đang được sử dụng/,
  );
});

test("copies the example settings and asks for configuration on a fresh machine", async (context) => {
  const { path: root, remove } = await mkdtempDisposable(join(tmpdir(), "adsync-launcher-"));
  context.after(remove);
  const home = join(root, "home");
  const resources = join(root, "resources");
  const template = join(resources, "deployment", ".env.example");
  const envFile = join(home, ".env");
  await mkdir(join(resources, "deployment"), { recursive: true });
  await writeFile(template, "POSTGRES_DB=adsync\n");
  context.mock.method(globalThis, "fetch", async () => {
    throw new TypeError("fetch failed", { cause: { code: "ECONNREFUSED" } });
  });

  await assert.rejects(
    ensureBackend(resources, home, undefined, new AbortController().signal),
    /Đã tạo tệp cấu hình/,
  );
  assert.equal(await readFile(envFile, "utf8"), "POSTGRES_DB=adsync\n");
});
