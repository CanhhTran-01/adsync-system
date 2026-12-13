package com.adsync.content.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.domain.MediaAsset.Metadata;
import com.adsync.content.domain.MediaFormat;
import org.junit.jupiter.api.Test;

class FfmpegMediaProcessorTest {
  @Test
  void parsesImageDimensionsWithoutDuration() {
    var metadata =
        FfmpegMediaProcessor.metadata(
            MediaFormat.PNG, "size=1200\ncodec_name=png\nwidth=320\nheight=180\nduration=N/A\n");
    assertThat(metadata).isEqualTo(new Metadata(null, 320, 180));
  }

  @Test
  void roundsVideoDurationUpToTheNextSecond() {
    var metadata =
        FfmpegMediaProcessor.metadata(
            MediaFormat.MP4,
            "size=1200\ncodec_name=h264\nwidth=320\nheight=180\nduration=1.240000\n");
    assertThat(metadata).isEqualTo(new Metadata(2, 320, 180));
  }

  @Test
  void rejectsMediaWithoutAReadablePacket() {
    assertThatThrownBy(
            () ->
                FfmpegMediaProcessor.metadata(
                    MediaFormat.WAV, "codec_name=pcm_s16le\nduration=4.000000\n"))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_MEDIA));
  }
}
