package com.adsync.content.application;

import com.adsync.content.domain.MediaAsset;
import com.adsync.content.domain.MediaAsset.Status;
import com.adsync.content.domain.MediaFormat.Type;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface MediaAssets {
  void save(MediaAsset asset);

  Optional<MediaAsset> findById(UUID id);

  Optional<MediaAsset> findByIdAndCreatedBy(UUID id, UUID createdBy);

  List<MediaAsset> findAllById(List<UUID> ids);

  Page<MediaAsset> findAll(
      UUID createdBy, Type mediaType, Status processingStatus, String keyword, Pageable page);
}
