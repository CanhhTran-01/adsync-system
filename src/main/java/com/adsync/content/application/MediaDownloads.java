package com.adsync.content.application;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.domain.MediaAsset;
import com.adsync.content.domain.MediaFormat.Type;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MediaDownloads {
  private final MediaAssets assets;
  private final MediaStorage storage;

  public void requireReady(UUID mediaId) {
    readyAsset(mediaId);
  }

  public void requireOwnedReady(UUID mediaId, UUID ownerId) {
    var asset =
        assets
            .findByIdAndCreatedBy(mediaId, ownerId)
            .orElseThrow(() -> new AppException(ErrorCode.MEDIA_NOT_FOUND));
    requireReady(asset);
  }

  public boolean exists(UUID mediaId) {
    return assets.findById(mediaId).isPresent();
  }

  public Download sign(UUID mediaId, Duration lifetime) {
    MediaAsset asset = readyAsset(mediaId);
    return new Download(
        storage.presignDownload(asset.storageKey(), lifetime),
        asset.checksum(),
        asset.format().getType());
  }

  private MediaAsset readyAsset(UUID mediaId) {
    MediaAsset asset =
        assets.findById(mediaId).orElseThrow(() -> new AppException(ErrorCode.MEDIA_NOT_FOUND));
    requireReady(asset);
    return asset;
  }

  private static void requireReady(MediaAsset asset) {
    if (asset.processingStatus() != MediaAsset.Status.READY) {
      throw new AppException(ErrorCode.MEDIA_NOT_READY);
    }
  }

  public record Download(String url, String checksumSha256, Type mediaType) {}
}
