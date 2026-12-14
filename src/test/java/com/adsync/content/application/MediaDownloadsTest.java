package com.adsync.content.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.domain.MediaAsset;
import com.adsync.content.domain.MediaAsset.Status;
import com.adsync.content.domain.MediaFormat;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MediaDownloadsTest {
  private final MediaAssets assets = mock(MediaAssets.class);
  private final MediaStorage storage = mock(MediaStorage.class);
  private final MediaDownloads downloads = new MediaDownloads(assets, storage);
  private final UUID mediaId = UUID.randomUUID();

  @Test
  void signsTheOriginalReadyMp4AndIncludesVideoMetadata() {
    register(Status.READY);
    var lifetime = Duration.ofMinutes(5);
    when(storage.presignDownload("original.mp4", lifetime)).thenReturn("http://storage/video");

    assertThat(downloads.sign(mediaId, lifetime))
        .isEqualTo(
            new MediaDownloads.Download(
                "http://storage/video", "checksum", MediaFormat.Type.VIDEO));
  }

  @Test
  void refusesToSignFailedMedia() {
    register(Status.FAILED);

    assertThatThrownBy(() -> downloads.sign(mediaId, Duration.ofMinutes(5)))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.MEDIA_NOT_READY));
    verifyNoInteractions(storage);
  }

  private void register(Status status) {
    Instant now = Instant.now();
    when(assets.findById(mediaId))
        .thenReturn(
            Optional.of(
                new MediaAsset(
                    mediaId,
                    "clip.mp4",
                    MediaFormat.MP4,
                    1000,
                    "checksum",
                    "original.mp4",
                    null,
                    status,
                    null,
                    UUID.randomUUID(),
                    now,
                    now)));
  }
}
