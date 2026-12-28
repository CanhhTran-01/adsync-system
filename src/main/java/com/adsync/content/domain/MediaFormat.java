package com.adsync.content.domain;

import static java.nio.charset.StandardCharsets.US_ASCII;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum MediaFormat {
  JPEG("jpg", "image/jpeg", Type.IMAGE),
  PNG("png", "image/png", Type.IMAGE),
  MP4("mp4", "video/mp4", Type.VIDEO),
  MJPEG("mjpeg", "video/mjpeg", Type.VIDEO),
  MP3("mp3", "audio/mpeg", Type.AUDIO),
  WAV("wav", "audio/wav", Type.AUDIO);

  private final String extension;
  private final String mimeType;
  private final Type type;

  public static Optional<MediaFormat> fromExtension(String extension) {
    String lower = extension.toLowerCase(Locale.ROOT);
    return Arrays.stream(values())
        .filter(
            format -> format.extension.equals(lower) || (format == JPEG && lower.equals("jpeg")))
        .findFirst();
  }

  public boolean matchesSignature(byte[] header) {
    if (header.length < 12) {
      return false;
    }
    return switch (this) {
      // MJPEG bắt đầu bằng một ảnh JPEG. FFprobe sẽ kiểm tra số khung hình khi xử lý video.
      case JPEG, MJPEG ->
          header[0] == (byte) 0xff && header[1] == (byte) 0xd8 && header[2] == (byte) 0xff;
      case PNG ->
          Arrays.equals(
              header, 0, 8, new byte[] {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10}, 0, 8);
      case MP4 -> ascii(header, 4, 4).equals("ftyp") && isMp4Brand(ascii(header, 8, 4));
      case MP3 -> ascii(header, 0, 3).equals("ID3") || isMpegLayerThree(header);
      case WAV -> ascii(header, 0, 4).equals("RIFF") && ascii(header, 8, 4).equals("WAVE");
    };
  }

  private static boolean isMp4Brand(String brand) {
    return brand.matches("isom|iso[2-9]|mp4[12]|avc1|dash|M4V |MSNV");
  }

  private static boolean isMpegLayerThree(byte[] header) {
    return header[0] == (byte) 0xff && (header[1] & 0xe6) == 0xe2;
  }

  private static String ascii(byte[] header, int offset, int length) {
    return new String(header, offset, length, US_ASCII);
  }

  public enum Type {
    IMAGE,
    VIDEO,
    AUDIO
  }
}
