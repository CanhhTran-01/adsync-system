import assert from "node:assert/strict";
import { test } from "node:test";
import { readServerEvents } from "../src/api/sse.ts";

function content(...chunks: Uint8Array[]) {
  return new ReadableStream<Uint8Array>({
    start(controller) {
      for (const chunk of chunks) controller.enqueue(chunk);
      controller.close();
    },
  });
}

test("decodes split UTF-8, ignores heartbeats, and reads events as they arrive", async () => {
  const encoder = new TextEncoder();
  const token = encoder.encode('event:token\r\ndata:{"step":"campaigns","text":"Tết "}\r\n\r\n');
  const split = token.indexOf(0xe1) + 1;
  const stream = content(encoder.encode(":keep-alive\n\n"), token.slice(0, split), token.slice(split),
    encoder.encode("event:done\ndata:{}\n\n"));

  assert.deepEqual(await Array.fromAsync(readServerEvents(stream)), [
    { name: "token", data: '{"step":"campaigns","text":"Tết "}' },
    { name: "done", data: "{}" },
  ]);
});

test("preserves multiline data and discards an unterminated frame", async () => {
  const stream = content(new TextEncoder().encode("event:token\ndata: line 1\ndata: line 2\n\nevent:preview\ndata:{"));

  assert.deepEqual(await Array.fromAsync(readServerEvents(stream)), [
    { name: "token", data: "line 1\nline 2" },
  ]);
});
