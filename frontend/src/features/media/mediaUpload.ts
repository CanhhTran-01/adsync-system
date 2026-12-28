const formats = {
  JPEG: [".jpg", ".jpeg"],
  PNG: [".png"],
  MP4: [".mp4"],
  MJPEG: [".mjpeg"],
  MP3: [".mp3"],
  WAV: [".wav"],
};

const extensions = Object.values(formats).flat();
export const mediaAccept = extensions.join(",");
export const mediaFormatList = new Intl.ListFormat("vi-VN", { type: "disjunction" }).format(Object.keys(formats));

export function mediaUploadError(file: Pick<File, "name" | "size">) {
  if (file.size === 0) return "Tệp đang rỗng. Hãy chọn tệp khác.";

  // Trình duyệt có thể bỏ trống MIME của tệp MJPEG. Backend sẽ kiểm tra nội dung thực tế.
  const name = file.name.trim().toLowerCase();
  const dot = name.lastIndexOf(".");
  if (dot <= 0 || !extensions.includes(name.slice(dot))) return `Hãy chọn tệp ${mediaFormatList}.`;
  return null;
}
