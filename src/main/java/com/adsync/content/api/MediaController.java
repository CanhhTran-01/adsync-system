package com.adsync.content.api;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.application.MediaCatalog;
import com.adsync.content.application.MediaUploadService;
import com.adsync.content.domain.MediaAsset;
import com.adsync.content.domain.MediaAsset.Status;
import com.adsync.content.domain.MediaFormat.Type;
import com.adsync.identity.application.CurrentUser;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/media")
@RequiredArgsConstructor
class MediaController {
  private final MediaUploadService uploads;
  private final MediaCatalog catalog;

  @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  ResponseEntity<MediaResponse> upload(
      @RequestPart("file") MultipartFile file, @AuthenticationPrincipal CurrentUser user) {
    MediaAsset asset;
    try (var input = file.getInputStream()) {
      asset = uploads.upload(file.getOriginalFilename(), file.getSize(), input, user.id());
    } catch (IOException error) {
      throw new AppException(ErrorCode.MEDIA_UPLOAD_FAILED, error);
    }
    return ResponseEntity.created(URI.create("/api/v1/media/" + asset.id()))
        .body(MediaResponse.from(asset, null));
  }

  @GetMapping
  MediaPage list(
      @AuthenticationPrincipal CurrentUser user,
      @RequestParam(required = false) Type mediaType,
      @RequestParam(required = false) Status processingStatus,
      @RequestParam(required = false) @Size(max = 255) String keyword,
      @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    var pageRequest = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
    Page<MediaAsset> results =
        catalog.list(user, mediaType, processingStatus, keyword, pageRequest);
    var uploaders = catalog.uploaderNames(user, results.getContent());
    return new MediaPage(
        results
            .map(asset -> MediaResponse.from(asset, uploaders.get(asset.createdBy())))
            .getContent(),
        results.getNumber(),
        results.getSize(),
        results.getTotalElements(),
        results.getTotalPages());
  }

  @GetMapping("/{mediaId}")
  MediaResponse get(@PathVariable UUID mediaId, @AuthenticationPrincipal CurrentUser user) {
    MediaAsset asset = catalog.get(user, mediaId);
    return MediaResponse.from(
        asset, catalog.uploaderNames(user, List.of(asset)).get(asset.createdBy()));
  }

  record MediaPage(
      List<MediaResponse> items, int page, int size, long totalElements, int totalPages) {}

  record MediaResponse(
      UUID mediaId,
      String originalName,
      Type mediaType,
      String mimeType,
      String fileExtension,
      long fileSize,
      String checksum,
      Status processingStatus,
      Integer durationSeconds,
      Integer width,
      Integer height,
      boolean hasThumbnail,
      UUID createdBy,
      String createdByName,
      Instant createdAt,
      Instant updatedAt) {
    static MediaResponse from(MediaAsset asset, String createdByName) {
      return new MediaResponse(
          asset.id(),
          asset.originalName(),
          asset.format().getType(),
          asset.format().getMimeType(),
          asset.format().getExtension(),
          asset.fileSize(),
          asset.checksum(),
          asset.processingStatus(),
          asset.metadata().durationSeconds(),
          asset.metadata().width(),
          asset.metadata().height(),
          asset.thumbnailKey() != null,
          asset.createdBy(),
          createdByName,
          asset.createdAt(),
          asset.updatedAt());
    }
  }
}
