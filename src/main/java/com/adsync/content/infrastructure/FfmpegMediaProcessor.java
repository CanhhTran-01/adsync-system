package com.adsync.content.infrastructure;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.application.MediaProcessor;
import com.adsync.content.domain.MediaAsset.Metadata;
import com.adsync.content.domain.MediaFormat;
import com.adsync.content.domain.MediaFormat.Type;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class FfmpegMediaProcessor implements MediaProcessor {
  private static final int TIMEOUT_SECONDS = 30;
  private static final long MAX_PIXELS = 33_177_600;

  private final String ffmpeg;
  private final String ffprobe;

  FfmpegMediaProcessor(
      @Value("${adsync.content.ffmpeg}") String ffmpeg,
      @Value("${adsync.content.ffprobe}") String ffprobe) {
    this.ffmpeg = ffmpeg;
    this.ffprobe = ffprobe;
  }

  @Override
  public Metadata process(MediaFormat format, Path source, Path thumbnail) {
    Metadata metadata = probe(format, source);
    if (format.getType() != Type.AUDIO) {
      makeThumbnail(format, source, thumbnail);
    }
    return metadata;
  }

  private Metadata probe(MediaFormat format, Path source) {
    var command = new ArrayList<>(List.of(ffprobe, "-v", "error"));
    command.addAll(inputOptions(format, source));
    command.addAll(
        List.of(
            "-select_streams",
            format.getType() == Type.AUDIO ? "a:0" : "V:0",
            "-read_intervals",
            "%+#1",
            "-show_packets",
            "-show_entries",
            "packet=size:stream=codec_name,width,height:format=duration",
            "-of",
            "default=nw=1"));
    return metadata(format, run(command));
  }

  static Metadata metadata(MediaFormat format, String probeOutput) {
    var properties = new Properties();
    try {
      properties.load(new StringReader(probeOutput));
      String codec = properties.getProperty("codec_name");
      if (codec == null
          || codec.equals("unknown")
          || (format == MediaFormat.MP3 && !codec.equals("mp3"))) {
        throw new AppException(ErrorCode.INVALID_MEDIA);
      }
      positiveInt(properties.getProperty("size", "0"));
      Integer duration = format.getType() == Type.IMAGE ? null : durationSeconds(properties);
      if (format.getType() == Type.AUDIO) {
        return new Metadata(duration, null, null);
      }
      int width = positiveInt(properties.getProperty("width", "0"));
      int height = positiveInt(properties.getProperty("height", "0"));
      if ((long) width * height > MAX_PIXELS) {
        throw new AppException(ErrorCode.INVALID_MEDIA);
      }
      return new Metadata(duration, width, height);
    } catch (IOException | NumberFormatException | ArithmeticException error) {
      throw new AppException(ErrorCode.INVALID_MEDIA, error);
    }
  }

  private static int positiveInt(String value) {
    int number = Integer.parseInt(value);
    if (number < 1) {
      throw new AppException(ErrorCode.INVALID_MEDIA);
    }
    return number;
  }

  private static int durationSeconds(Properties properties) {
    var duration = new BigDecimal(properties.getProperty("duration", "0"));
    if (duration.signum() <= 0) {
      throw new AppException(ErrorCode.INVALID_MEDIA);
    }
    return duration.setScale(0, RoundingMode.CEILING).intValueExact();
  }

  private void makeThumbnail(MediaFormat format, Path source, Path thumbnail) {
    var command =
        new ArrayList<>(
            List.of(ffmpeg, "-v", "error", "-nostdin", "-xerror", "-filter_threads", "1"));
    command.addAll(inputOptions(format, source));
    command.addAll(
        List.of(
            "-map",
            "0:V:0",
            "-frames:v",
            "1",
            "-vf",
            "scale=w='min(640,iw)':h='min(640,ih)':force_original_aspect_ratio=decrease",
            "-c:v",
            "mjpeg",
            "-threads",
            "1",
            "-q:v",
            "3",
            "-f",
            "image2",
            "-update",
            "1",
            thumbnail.toString()));
    run(command);
    try {
      if (!Files.isRegularFile(thumbnail) || Files.size(thumbnail) == 0) {
        throw new AppException(ErrorCode.INVALID_MEDIA);
      }
    } catch (IOException error) {
      throw new AppException(ErrorCode.MEDIA_PROCESSOR_UNAVAILABLE, error);
    }
  }

  private static List<String> inputOptions(MediaFormat format, Path source) {
    String demuxer =
        switch (format) {
          case JPEG -> "jpeg_pipe";
          case PNG -> "png_pipe";
          case MP4 -> "mov";
          case MP3 -> "mp3";
          case WAV -> "wav";
        };
    return List.of(
        "-max_alloc",
        "134217728",
        "-threads",
        "1",
        "-max_streams",
        "16",
        "-protocol_whitelist",
        "file",
        "-err_detect",
        "explode",
        "-f",
        demuxer,
        "-i",
        source.toString());
  }

  private static String run(List<String> command) {
    Process process = null;
    try {
      // FFprobe chỉ in vài trường của một stream và một packet. FFmpeg ghi JPEG ra file.
      process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
      try (var output = process.getInputStream();
          var input = process.getOutputStream()) {
        if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
          throw new AppException(ErrorCode.MEDIA_PROCESSOR_UNAVAILABLE);
        }
        if (process.exitValue() != 0) {
          throw new AppException(ErrorCode.INVALID_MEDIA);
        }
        return new String(output.readNBytes(4096), StandardCharsets.UTF_8);
      }
    } catch (IOException error) {
      throw new AppException(ErrorCode.MEDIA_PROCESSOR_UNAVAILABLE, error);
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      throw new AppException(ErrorCode.MEDIA_PROCESSOR_UNAVAILABLE, error);
    } finally {
      if (process != null && process.isAlive()) {
        process.destroyForcibly();
      }
    }
  }
}
