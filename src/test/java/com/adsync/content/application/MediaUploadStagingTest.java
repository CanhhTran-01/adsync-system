package com.adsync.content.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.domain.MediaFormat;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

class MediaUploadStagingTest {
  private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 13};

  @Test
  void streamsAndHashesTheWholeFileAndRemovesTheTemporaryFolder() throws Exception {
    Path directory;
    try (var file =
        new MediaUploadStaging("1MB")
            .stage("C:\\fakepath\\banner.PNG", PNG.length, new ByteArrayInputStream(PNG))) {
      directory = file.source().getParent();
      assertThat(file.name()).isEqualTo("banner.PNG");
      assertThat(file.format()).isEqualTo(MediaFormat.PNG);
      assertThat(file.size()).isEqualTo(PNG.length);
      assertThat(Files.readAllBytes(file.source())).isEqualTo(PNG);
      assertThat(file.checksum())
          .isEqualTo(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(PNG)));
    }
    assertThat(directory).doesNotExist();
  }

  @Test
  void rejectsAMismatchBetweenSignatureAndExtension() {
    assertThatThrownBy(
            () ->
                new MediaUploadStaging("1MB")
                    .stage("banner.jpg", PNG.length, new ByteArrayInputStream(PNG)))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.UNSUPPORTED_MEDIA));
  }

  @Test
  void rejectsMp4RenamedToMjpeg() {
    byte[] mp4 = {0, 0, 0, 24, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm'};
    assertThatThrownBy(
            () ->
                new MediaUploadStaging("1MB")
                    .stage("clip.mjpeg", mp4.length, new ByteArrayInputStream(mp4)))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.UNSUPPORTED_MEDIA));
  }

  @Test
  void rejectsMjpegWhenTheLastFrameIsTruncated() {
    byte[] truncated = HexFormat.of().parseHex("ffd8ffe00004abcdffd9ffd8ffe00004abcd");
    assertThatThrownBy(
            () ->
                new MediaUploadStaging("1MB")
                    .stage("cut.mjpeg", truncated.length, new ByteArrayInputStream(truncated)))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_MEDIA));
  }

  @Test
  void enforcesTheLimitAgainstActualSize() {
    byte[] contents = new byte[20];
    System.arraycopy(PNG, 0, contents, 0, PNG.length);
    assertThatThrownBy(
            () ->
                new MediaUploadStaging("15B")
                    .stage("banner.png", PNG.length, new ByteArrayInputStream(contents)))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.MEDIA_TOO_LARGE));
  }
}
