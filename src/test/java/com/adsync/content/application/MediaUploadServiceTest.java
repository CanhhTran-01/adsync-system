package com.adsync.content.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.domain.MediaAsset;
import com.adsync.content.domain.MediaAsset.Metadata;
import com.adsync.content.domain.MediaAsset.Status;
import com.adsync.content.domain.MediaFormat;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class MediaUploadServiceTest {
  private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, 0, 0, 13};
  private static final Metadata DIMENSIONS = new Metadata(null, 640, 360);

  private final MediaAssets assets = mock(MediaAssets.class);
  private final MediaStorage storage = mock(MediaStorage.class);
  private final MediaProcessor processor = mock(MediaProcessor.class);
  private final UUID uploader = UUID.randomUUID();
  private final MediaUploadService service =
      new MediaUploadService(new MediaUploadStaging("1MB"), assets, storage, processor);

  @Test
  void storesMjpegAsVideoWithAJpegThumbnail() throws IOException {
    var frames = new ByteArrayOutputStream();
    var frame = new BufferedImage(160, 128, BufferedImage.TYPE_INT_RGB);
    ImageIO.write(frame, "jpeg", frames);
    ImageIO.write(frame, "jpeg", frames);
    var metadata = new Metadata(1, 160, 128);
    when(processor.process(eq(MediaFormat.MJPEG), any(), any())).thenReturn(metadata);

    var saved =
        service.upload(
            "demo.MJPEG", frames.size(), new ByteArrayInputStream(frames.toByteArray()), uploader);

    assertThat(saved.format()).isEqualTo(MediaFormat.MJPEG);
    assertThat(saved.format().getType()).isEqualTo(MediaFormat.Type.VIDEO);
    assertThat(saved.metadata()).isEqualTo(metadata);
    assertThat(saved.processingStatus()).isEqualTo(Status.READY);
    assertThat(saved.storageKey()).startsWith("originals/videos/").endsWith(".mjpeg");
    assertThat(saved.thumbnailKey()).startsWith("thumbnails/videos/").endsWith(".jpg");
    verify(storage).put(eq(saved.storageKey()), any(), eq("video/mjpeg"));
    verify(storage).put(eq(saved.thumbnailKey()), any(), eq("image/jpeg"));
    verify(assets).save(saved);
  }

  @Test
  void persistsReadyOnlyAfterStoringTheOriginalAndThumbnail() {
    succeedsAtProcessing();
    var saved = uploadPng();
    var source = ArgumentCaptor.forClass(Path.class);
    var thumbnail = ArgumentCaptor.forClass(Path.class);
    var calls = inOrder(assets, storage, processor);
    calls.verify(assets).save(argThat(asset -> asset.processingStatus() == Status.UPLOADING));
    calls.verify(storage).put(eq(saved.storageKey()), source.capture(), eq("image/png"));
    calls.verify(assets).save(argThat(asset -> asset.processingStatus() == Status.PROCESSING));
    calls
        .verify(processor)
        .process(eq(MediaFormat.PNG), eq(source.getValue()), thumbnail.capture());
    calls.verify(storage).put(saved.thumbnailKey(), thumbnail.getValue(), "image/jpeg");
    calls.verify(assets).save(saved);
    calls.verifyNoMoreInteractions();
    assertThat(saved.processingStatus()).isEqualTo(Status.READY);
    assertThat(saved.metadata()).isEqualTo(DIMENSIONS);
    assertThat(saved.createdBy()).isEqualTo(uploader);
    assertThat(saved.storageKey())
        .matches("originals/images/\\d{4}/\\d{2}/" + saved.id() + "\\.png");
    assertThat(source.getValue().getParent()).doesNotExist();
  }

  @Test
  void deletesBothObjectsWhenReadyCannotBeCommitted() {
    succeedsAtProcessing();
    var databaseFailure = new IllegalStateException("commit failed");
    doThrow(databaseFailure)
        .when(assets)
        .save(argThat(asset -> asset.processingStatus() == Status.READY));

    assertThatThrownBy(this::uploadPng)
        .isInstanceOfSatisfying(
            AppException.class,
            error -> {
              assertThat(error.getErrorCode()).isEqualTo(ErrorCode.MEDIA_UPLOAD_FAILED);
              assertThat(error.getCause()).isSameAs(databaseFailure);
            });

    var ready = ArgumentCaptor.forClass(MediaAsset.class);
    var failed = ArgumentCaptor.forClass(MediaAsset.class);
    var calls = inOrder(assets, storage);
    calls.verify(assets).save(argThat(asset -> asset.processingStatus() == Status.UPLOADING));
    calls.verify(assets).save(argThat(asset -> asset.processingStatus() == Status.PROCESSING));
    calls.verify(assets).save(ready.capture());
    calls.verify(storage).delete(ready.getValue().thumbnailKey());
    calls.verify(storage).delete(ready.getValue().storageKey());
    calls.verify(assets).save(failed.capture());
    assertThat(failed.getValue().processingStatus()).isEqualTo(Status.FAILED);
    assertThat(failed.getValue().thumbnailKey()).isNull();
  }

  @Test
  void deletesTheOriginalAndRecordsFailureIfTheProcessorRejectsMedia() {
    doThrow(new AppException(ErrorCode.INVALID_MEDIA)).when(processor).process(any(), any(), any());

    assertThatThrownBy(this::uploadPng)
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_MEDIA));

    var failed = ArgumentCaptor.forClass(MediaAsset.class);
    var calls = inOrder(assets, storage);
    calls.verify(assets).save(argThat(asset -> asset.processingStatus() == Status.UPLOADING));
    calls.verify(assets).save(argThat(asset -> asset.processingStatus() == Status.PROCESSING));
    calls.verify(storage).delete(any());
    calls.verify(assets).save(failed.capture());
    calls.verifyNoMoreInteractions();
    assertThat(failed.getValue().processingStatus()).isEqualTo(Status.FAILED);
  }

  @Test
  void rejectsInvalidMediaBeforeCreatingAnyDatabaseRowOrObject() {
    assertThatThrownBy(
            () -> service.upload("wrong.mp4", PNG.length, new ByteArrayInputStream(PNG), uploader))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.UNSUPPORTED_MEDIA));
    verifyNoInteractions(assets, storage, processor);
  }

  private void succeedsAtProcessing() {
    when(processor.process(any(), any(), any())).thenReturn(DIMENSIONS);
  }

  private MediaAsset uploadPng() {
    return service.upload("banner.png", PNG.length, new ByteArrayInputStream(PNG), uploader);
  }
}
