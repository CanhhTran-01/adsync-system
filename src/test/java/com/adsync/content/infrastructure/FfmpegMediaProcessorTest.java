package com.adsync.content.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.domain.MediaAsset.Metadata;
import com.adsync.content.domain.MediaFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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

  @ParameterizedTest
  @CsvSource({"2,1", "10,1", "11,2", "375,38"})
  void calculatesMjpegDurationAtTheEsp32FrameRate(int frames, int seconds) {
    var output =
        "codec_name=mjpeg\nprofile=Baseline\nwidth=160\nheight=128\n"
            + "nb_read_frames=%d\nnb_read_packets=%d\n".formatted(frames, frames);
    assertThat(FfmpegMediaProcessor.metadata(MediaFormat.MJPEG, output))
        .isEqualTo(new Metadata(seconds, 160, 128));
  }

  @ParameterizedTest
  @CsvSource({
    "mjpeg,Baseline,1,1",
    "mjpeg,Baseline,0,0",
    "mjpeg,Baseline,374,375",
    "mjpeg,Baseline,N/A,375",
    "mjpeg,Baseline,375,N/A",
    "mjpeg,Progressive,375,375",
    "h264,Baseline,375,375"
  })
  void rejectsInvalidMjpegStreams(String codec, String profile, String frames, String packets) {
    var output =
        "codec_name=%s\nprofile=%s\nwidth=160\nheight=128\n".formatted(codec, profile)
            + "nb_read_frames=%s\nnb_read_packets=%s\n".formatted(frames, packets);
    assertThatThrownBy(() -> FfmpegMediaProcessor.metadata(MediaFormat.MJPEG, output))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_MEDIA));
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
