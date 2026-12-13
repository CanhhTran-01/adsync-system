package com.adsync.content.infrastructure;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.application.MediaStorage;
import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.RemoveObjectArgs;
import io.minio.UploadObjectArgs;
import io.minio.errors.ErrorResponseException;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class MinioMediaStorage implements MediaStorage {
  private static final String BUCKET = "adsync-media";

  private final MinioClient client;
  private boolean bucketReady;

  MinioMediaStorage(
      @Value("${adsync.content.storage.endpoint}") String endpoint,
      @Value("${adsync.content.storage.access-key}") String accessKey,
      @Value("${adsync.content.storage.secret-key}") String secretKey) {
    var builder = MinioClient.builder().endpoint(endpoint);
    if (!accessKey.isBlank() && !secretKey.isBlank()) {
      builder.credentials(accessKey, secretKey);
    }
    client = builder.build();
    client.setTimeout(5_000, 30_000, 30_000);
  }

  @Override
  public void put(String key, Path file, String mimeType) {
    try {
      ensureBucket();
      client.uploadObject(
          UploadObjectArgs.builder()
              .bucket(BUCKET)
              .object(key)
              .contentType(mimeType)
              .filename(file.toString())
              .build());
    } catch (Exception error) {
      throw new AppException(ErrorCode.MEDIA_STORAGE_UNAVAILABLE, error);
    }
  }

  @Override
  public void delete(String key) {
    try {
      client.removeObject(RemoveObjectArgs.builder().bucket(BUCKET).object(key).build());
    } catch (Exception error) {
      throw new AppException(ErrorCode.MEDIA_STORAGE_UNAVAILABLE, error);
    }
  }

  private synchronized void ensureBucket() throws Exception {
    if (bucketReady) {
      return;
    }
    if (!client.bucketExists(BucketExistsArgs.builder().bucket(BUCKET).build())) {
      try {
        // Bucket mới mặc định là private.
        client.makeBucket(MakeBucketArgs.builder().bucket(BUCKET).build());
      } catch (ErrorResponseException error) {
        if (!"BucketAlreadyOwnedByYou".equals(error.errorResponse().code())) {
          throw error;
        }
      }
    }
    bucketReady = true;
  }
}
