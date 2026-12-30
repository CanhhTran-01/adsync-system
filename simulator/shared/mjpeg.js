import { PlaybackError } from "./media.js";

function invalidVideo() {
  return new PlaybackError("INVALID_MEDIA", "Video MJPEG bị lỗi. Hãy tạo lại tệp bằng convert_to_mjpeg.py.");
}

// Dùng cùng nhãn COM và tốc độ mặc định với ESP32 và FfmpegMediaProcessor.
function frameRate(header) {
  const decoder = new TextDecoder();
  if (header[2] !== 0xff || header[3] !== 0xfe
      || decoder.decode(header.subarray(6, 17)) !== "ADSYNC-FPS=") return 10;
  const digits = decoder.decode(header.subarray(17, 19));
  if (header[4] !== 0 || header[5] !== 15 || !/^\d{2}$/.test(digits)
      || Number(digits) < 1 || Number(digits) > 60) throw invalidVideo();
  return Number(digits);
}

export async function openMjpeg(blob, signal) {
  // Tệp trong OPFS không có đuôi hay MIME. Chỉ nhận luồng video bắt đầu bằng JPEG.
  const header = new Uint8Array(await blob.slice(0, 19).arrayBuffer());
  signal.throwIfAborted();
  if (header[0] !== 0xff || header[1] !== 0xd8) return null;
  const fps = frameRate(header);
  const offsets = await frameOffsets(blob, signal);
  return new MjpegPlayer(blob, offsets, fps);
}

// Chỉ giữ vị trí khung để tua hoặc phát lại, kể cả khi dấu JPEG nằm vắt qua hai khối.
async function frameOffsets(blob, signal) {
  const offsets = [0];
  let position = 0;
  let start = 0;
  let previous;
  for await (const chunk of blob.stream()) {
    signal.throwIfAborted();
    for (let i = 0; i < chunk.length; i++, position++) {
      const byte = chunk[i];
      if (position === start && byte !== 0xff) throw invalidVideo();
      if (position === start + 1 && byte !== 0xd8) throw invalidVideo();
      if (previous === 0xff && byte === 0xd9) {
        start = position + 1;
        offsets.push(start);
      }
      previous = byte;
    }
  }
  if (offsets.length < 3 || start !== blob.size) throw invalidVideo();
  return offsets;
}

class MjpegPlayer {
  element = document.createElement("canvas");
  #context = this.element.getContext("2d");
  #timer;
  #stopped = false;

  constructor(blob, offsets, fps) {
    this.blob = blob;
    this.offsets = offsets;
    this.fps = fps;
    this.element.setAttribute("aria-label", "Video MJPEG");
  }

  stop() {
    this.#stopped = true;
    clearTimeout(this.#timer);
  }

  async play(startAt = Date.now()) {
    this.startAt = startAt;
    return this.#draw(this.#currentFrame());
  }

  // Tính theo giờ bắt đầu thay vì cộng dồn thời gian giải mã từng khung.
  #currentFrame() {
    return Math.max(0, Math.floor((Date.now() - this.startAt + 0.5) * this.fps / 1000));
  }

  async #draw(index) {
    if (index >= this.offsets.length - 1) return false;
    const frame = this.blob.slice(this.offsets[index], this.offsets[index + 1], "image/jpeg");
    const bitmap = await createImageBitmap(frame);
    try {
      if (this.#stopped) return false;
      if (this.element.width !== bitmap.width) this.element.width = bitmap.width;
      if (this.element.height !== bitmap.height) this.element.height = bitmap.height;
      this.#context.drawImage(bitmap, 0, 0);
    } finally {
      bitmap.close();
    }
    const due = this.startAt + Math.round((index + 1) * 1000 / this.fps);
    this.#timer = setTimeout(() => this.#advance(index + 1), Math.max(0, due - Date.now()));
    return true;
  }

  async #advance(next) {
    try {
      const drawn = await this.#draw(Math.max(next, this.#currentFrame()));
      if (!drawn && !this.#stopped) this.element.dispatchEvent(new Event("ended"));
    } catch {
      if (!this.#stopped) this.element.dispatchEvent(new Event("error"));
    }
  }
}
