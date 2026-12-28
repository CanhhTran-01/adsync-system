package com.adsync.content.application;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.domain.MediaFormat;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.unit.DataSize;

@Slf4j
@Component
class MediaUploadStaging {
  private final long maxBytes;

  MediaUploadStaging(@Value("${adsync.content.max-file-size}") String maxFileSize) {
    maxBytes = DataSize.parse(maxFileSize).toBytes();
    if (maxBytes < 1) {
      throw new IllegalArgumentException("Media upload limit must be positive");
    }
  }

  StagedMedia stage(String filename, long declaredSize, InputStream input) throws IOException {
    if (declaredSize > maxBytes) {
      throw new AppException(ErrorCode.MEDIA_TOO_LARGE);
    }
    if (declaredSize <= 0) {
      throw new AppException(ErrorCode.INVALID_MEDIA);
    }
    String name = originalName(filename);
    String extension = name.substring(name.lastIndexOf('.') + 1);
    MediaFormat format =
        MediaFormat.fromExtension(extension)
            .orElseThrow(() -> new AppException(ErrorCode.UNSUPPORTED_MEDIA));
    byte[] header = input.readNBytes(12);
    if (header.length > maxBytes) {
      throw new AppException(ErrorCode.MEDIA_TOO_LARGE);
    }
    if (!format.matchesSignature(header)) {
      throw new AppException(ErrorCode.UNSUPPORTED_MEDIA);
    }
    Path directory = Files.createTempDirectory("adsync-media-");
    Path source = directory.resolve("source." + format.getExtension());
    try {
      return write(source, name, format, header, input);
    } catch (IOException | RuntimeException error) {
      deleteTemporary(source);
      deleteTemporary(directory);
      throw error;
    }
  }

  private StagedMedia write(
      Path source, String name, MediaFormat format, byte[] header, InputStream input)
      throws IOException {
    // Kiểm tra số byte thực tế và tính SHA-256 trong cùng lượt ghi file tạm.
    MessageDigest digest = sha256();
    long size = header.length;
    try (var output = new DigestOutputStream(Files.newOutputStream(source), digest)) {
      output.write(header);
      byte[] buffer = new byte[8192];
      for (int read; (read = input.read(buffer)) != -1; ) {
        size += read;
        if (size > maxBytes) {
          throw new AppException(ErrorCode.MEDIA_TOO_LARGE);
        }
        output.write(buffer, 0, read);
      }
    }
    if (format == MediaFormat.MJPEG) {
      verifyMjpegEnd(source, size);
    }
    return new StagedMedia(source, name, format, size, HexFormat.of().formatHex(digest.digest()));
  }

  private static void verifyMjpegEnd(Path source, long size) throws IOException {
    // FFprobe có thể đếm cả khung cuối thiếu dấu kết thúc JPEG, còn ESP32 sẽ bỏ khung đó.
    try (var file = new RandomAccessFile(source.toFile(), "r")) {
      file.seek(size - 2);
      if (file.readUnsignedShort() != 0xffd9) {
        throw new AppException(ErrorCode.INVALID_MEDIA);
      }
    }
  }

  private static String originalName(String filename) {
    if (filename == null) {
      throw new AppException(ErrorCode.INVALID_MEDIA);
    }
    int separator = Math.max(filename.lastIndexOf('/'), filename.lastIndexOf('\\'));
    String name = filename.substring(separator + 1).strip();
    if (name.isEmpty()
        || name.length() > 255
        || name.codePoints().anyMatch(Character::isISOControl)) {
      throw new AppException(ErrorCode.INVALID_MEDIA);
    }
    if (name.lastIndexOf('.') <= 0) {
      throw new AppException(ErrorCode.UNSUPPORTED_MEDIA);
    }
    return name;
  }

  private static MessageDigest sha256() {
    try {
      return MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException error) {
      throw new IllegalStateException(error);
    }
  }

  private static void deleteTemporary(Path path) {
    try {
      Files.deleteIfExists(path);
    } catch (IOException error) {
      log.warn("Không thể dọn file tạm {}", path, error);
    }
  }

  record StagedMedia(Path source, String name, MediaFormat format, long size, String checksum)
      implements AutoCloseable {
    Path thumbnail() {
      return source.resolveSibling("thumbnail.jpg");
    }

    @Override
    public void close() {
      deleteTemporary(thumbnail());
      deleteTemporary(source);
      deleteTemporary(source.getParent());
    }
  }
}
