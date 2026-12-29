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
  private static final int LEGACY_MJPEG_FPS = 10;
  private static final int MJPEG_HEADER_BYTES = 19;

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
    if (format == MediaFormat.MJPEG) {
      // Giới hạn kích thước ngay lúc giải mã vì cần đọc hết luồng để đếm khung hình.
      command.addAll(List.of("-max_pixels", Long.toString(MAX_PIXELS)));
    }
    command.addAll(inputOptions(format, source));
    command.addAll(List.of("-select_streams", format.getType() == Type.AUDIO ? "a:0" : "V:0"));
    if (format == MediaFormat.MJPEG) {
      command.addAll(
          List.of(
              "-count_frames",
              "-count_packets",
              "-show_entries",
              "stream=codec_name,profile,width,height,nb_read_frames,nb_read_packets"));
    } else {
      command.addAll(
          List.of(
              "-read_intervals",
              "%+#1",
              "-show_packets",
              "-show_entries",
              "packet=size:stream=codec_name,width,height:format=duration"));
    }
    command.addAll(List.of("-of", "default=nw=1"));
    int fps = format == MediaFormat.MJPEG ? readMjpegFps(source) : LEGACY_MJPEG_FPS;
    return metadata(format, run(command), fps);
  }

  // Chỉ đọc đoạn COM đầu tiên sau SOI. Tệp cũ không có nhãn vẫn phát ở 10 FPS.
  private static int readMjpegFps(Path source) {
    try (var input = Files.newInputStream(source)) {
      return mjpegFps(input.readNBytes(MJPEG_HEADER_BYTES));
    } catch (IOException error) {
      throw new AppException(ErrorCode.MEDIA_PROCESSOR_UNAVAILABLE, error);
    }
  }

  static int mjpegFps(byte[] header) {
    if (header.length < 17
        || header[0] != (byte) 0xff
        || header[1] != (byte) 0xd8
        || header[2] != (byte) 0xff
        || header[3] != (byte) 0xfe
        || !new String(header, 6, 11, StandardCharsets.US_ASCII).equals("ADSYNC-FPS=")) {
      return LEGACY_MJPEG_FPS;
    }
    if (header.length < MJPEG_HEADER_BYTES
        || header[4] != 0
        || header[5] != 15
        || header[17] < '0'
        || header[17] > '9'
        || header[18] < '0'
        || header[18] > '9') {
      throw new AppException(ErrorCode.INVALID_MEDIA);
    }
    int fps = (header[17] - '0') * 10 + header[18] - '0';
    if (fps < 1 || fps > 30) throw new AppException(ErrorCode.INVALID_MEDIA);
    return fps;
  }

  static Metadata metadata(MediaFormat format, String probeOutput) {
    return metadata(format, probeOutput, LEGACY_MJPEG_FPS);
  }

  static Metadata metadata(MediaFormat format, String probeOutput, int mjpegFps) {
    var properties = new Properties();
    try {
      properties.load(new StringReader(probeOutput));
      String codec = properties.getProperty("codec_name");
      if (codec == null
          || codec.equals("unknown")
          || (format == MediaFormat.MP3 && !codec.equals("mp3"))) {
        throw new AppException(ErrorCode.INVALID_MEDIA);
      }
      Integer duration = durationSeconds(format, properties, mjpegFps);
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

  private static Integer durationSeconds(MediaFormat format, Properties properties, int mjpegFps) {
    if (format == MediaFormat.MJPEG) {
      return mjpegDurationSeconds(properties, mjpegFps);
    }
    positiveInt(properties.getProperty("size", "0"));
    if (format.getType() == Type.IMAGE) {
      return null;
    }
    var duration = new BigDecimal(properties.getProperty("duration", "0"));
    if (duration.signum() <= 0) {
      throw new AppException(ErrorCode.INVALID_MEDIA);
    }
    return duration.setScale(0, RoundingMode.CEILING).intValueExact();
  }

  private static int mjpegDurationSeconds(Properties properties, int fps) {
    int frames = positiveInt(properties.getProperty("nb_read_frames", "0"));
    int packets = positiveInt(properties.getProperty("nb_read_packets", "0"));
    // Loại ảnh JPEG đổi đuôi và luồng có gói không giải mã được thành khung hình.
    if (!"mjpeg".equals(properties.getProperty("codec_name"))
        || !"Baseline".equals(properties.getProperty("profile"))
        || frames < 2
        || frames != packets) {
      throw new AppException(ErrorCode.INVALID_MEDIA);
    }
    return Math.ceilDiv(frames, fps);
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
          case MJPEG -> "mjpeg";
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
      // Giới hạn đầu ra ở metadata tổng hợp, không in từng khung hình của video.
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
