package com.adsync.content.application;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.application.MediaUploadStaging.StagedMedia;
import com.adsync.content.domain.MediaAsset;
import com.adsync.content.domain.MediaAsset.Metadata;
import com.adsync.content.domain.MediaAsset.Status;
import com.adsync.content.domain.MediaFormat.Type;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class MediaUploadService {
  private static final DateTimeFormatter KEY_DATE =
      DateTimeFormatter.ofPattern("uuuu/MM", Locale.ROOT).withZone(ZoneOffset.UTC);

  private final MediaUploadStaging staging;
  private final MediaAssets assets;
  private final MediaStorage storage;
  private final MediaProcessor processor;

  public MediaAsset upload(String filename, long size, InputStream input, UUID uploader) {
    try (StagedMedia file = staging.stage(filename, size, input)) {
      return store(file, uploader);
    } catch (IOException error) {
      log.error("Không thể đọc hoặc ghi file media tạm", error);
      throw new AppException(ErrorCode.MEDIA_UPLOAD_FAILED, error);
    }
  }

  private MediaAsset store(StagedMedia file, UUID uploader) {
    Instant now = Instant.now();
    UUID id = UUID.randomUUID();
    Type type = file.format().getType();
    String path = type.name().toLowerCase(Locale.ROOT) + "s/" + KEY_DATE.format(now) + "/" + id;
    String originalKey = "originals/" + path + "." + file.format().getExtension();
    String thumbnailKey = type == Type.AUDIO ? null : "thumbnails/" + path + ".jpg";
    MediaAsset asset =
        new MediaAsset(
            id,
            file.name(),
            file.format(),
            file.size(),
            file.checksum(),
            originalKey,
            null,
            Status.UPLOADING,
            new Metadata(null, null, null),
            uploader,
            now,
            now);
    try {
      assets.save(asset);
    } catch (RuntimeException error) {
      throw uploadError(id, error);
    }
    return process(asset, file, thumbnailKey);
  }

  private MediaAsset process(MediaAsset asset, StagedMedia file, String thumbnailKey) {
    boolean thumbnailAttempted = false;
    try {
      storage.put(asset.storageKey(), file.source(), file.format().getMimeType());
      assets.save(asset.processing());
      Metadata metadata = processor.process(file.format(), file.source(), file.thumbnail());
      if (thumbnailKey != null) {
        thumbnailAttempted = true;
        storage.put(thumbnailKey, file.thumbnail(), "image/jpeg");
      }
      MediaAsset ready = asset.ready(metadata, thumbnailKey);
      assets.save(ready);
      return ready;
    } catch (RuntimeException error) {
      // Một lệnh ghi có thể đã tới MinIO dù backend nhận lỗi, nên dọn cả key đã thử ghi.
      if (thumbnailAttempted) {
        deleteObject(thumbnailKey);
      }
      deleteObject(asset.storageKey());
      try {
        assets.save(asset.failed());
      } catch (RuntimeException failedSave) {
        log.error("Không thể lưu trạng thái FAILED cho media {}", asset.id(), failedSave);
      }
      throw uploadError(asset.id(), error);
    }
  }

  private void deleteObject(String key) {
    try {
      storage.delete(key);
    } catch (RuntimeException error) {
      log.warn("Không thể dọn object media {}", key, error);
    }
  }

  private static AppException uploadError(UUID mediaId, RuntimeException error) {
    if (error instanceof AppException applicationError) {
      if (applicationError.getErrorCode().getHttpStatus().is5xxServerError()) {
        log.error("Tải media {} thất bại", mediaId, error);
      }
      return applicationError;
    }
    log.error("Không thể lưu media {}", mediaId, error);
    return new AppException(ErrorCode.MEDIA_UPLOAD_FAILED, error);
  }
}
