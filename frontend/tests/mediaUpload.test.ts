import assert from "node:assert/strict";
import { test } from "node:test";
import { mediaAccept, mediaFormatList, mediaUploadError } from "../src/features/media/mediaUpload.ts";

test("offers MJPEG in the file picker and accepts it without a browser MIME type", () => {
  assert.ok(mediaAccept.split(",").includes(".mjpeg"));
  assert.match(mediaFormatList, /\bMJPEG\b/);
  for (const name of ["video-demo.mjpeg", "video.demo.MJPEG"]) {
    const file = new File(["data"], name);
    assert.equal(file.type, "");
    assert.equal(mediaUploadError(file), null);
  }
});

test("keeps all previously supported image, video and audio extensions", () => {
  for (const extension of [".jpg", ".jpeg", ".png", ".mp4", ".mp3", ".wav"]) {
    assert.ok(mediaAccept.split(",").includes(extension));
    assert.equal(mediaUploadError({ name: `demo${extension}`, size: 1 }), null);
  }
});

test("rejects empty files and filenames without a supported final extension", () => {
  assert.match(mediaUploadError({ name: "empty.mjpeg", size: 0 }) ?? "", /rỗng/);
  for (const name of ["demo.mjpg", "demo.mjpeg.exe", "demo", ".mjpeg"]) {
    assert.equal(mediaUploadError({ name, size: 1 }), `Hãy chọn tệp ${mediaFormatList}.`);
  }
});
