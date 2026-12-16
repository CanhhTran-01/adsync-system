package com.adsync.content.infrastructure;

import com.adsync.content.application.MediaAssets;
import com.adsync.content.domain.MediaAsset;
import com.adsync.content.domain.MediaAsset.Status;
import com.adsync.content.domain.MediaFormat.Type;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
class MediaAssetPersistence implements MediaAssets {
  private final JpaMediaAssets repository;

  @Override
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void save(MediaAsset asset) {
    // Mỗi trạng thái được commit trước khi luồng upload tiếp tục xử lý MinIO hoặc FFmpeg.
    repository.save(new MediaAssetEntity(asset));
  }

  @Override
  public Optional<MediaAsset> findById(UUID id) {
    return repository.findById(id).map(MediaAssetEntity::toDomain);
  }

  @Override
  public Optional<MediaAsset> findByIdAndCreatedBy(UUID id, UUID createdBy) {
    return repository.findByIdAndCreatedBy(id, createdBy).map(MediaAssetEntity::toDomain);
  }

  @Override
  public List<MediaAsset> findAllById(List<UUID> ids) {
    return repository.findAllById(ids).stream().map(MediaAssetEntity::toDomain).toList();
  }

  @Override
  public Page<MediaAsset> findAll(
      UUID createdBy, Type mediaType, Status status, String keyword, Pageable page) {
    Specification<MediaAssetEntity> filters =
        createdBy == null
            ? Specification.unrestricted()
            : (root, query, builder) -> builder.equal(root.get("createdBy"), createdBy);
    if (mediaType != null) {
      filters =
          filters.and((root, query, builder) -> builder.equal(root.get("mediaType"), mediaType));
    }
    if (status != null) {
      filters =
          filters.and(
              (root, query, builder) -> builder.equal(root.get("processingStatus"), status));
    }
    if (keyword != null && !keyword.isBlank()) {
      String term =
          keyword
              .strip()
              .toLowerCase(Locale.ROOT)
              .replace("!", "!!")
              .replace("%", "!%")
              .replace("_", "!_");
      filters =
          filters.and(
              (root, query, builder) ->
                  builder.like(builder.lower(root.get("originalName")), "%" + term + "%", '!'));
    }
    return repository.findAll(filters, page).map(MediaAssetEntity::toDomain);
  }
}
