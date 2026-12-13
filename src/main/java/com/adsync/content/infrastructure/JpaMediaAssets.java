package com.adsync.content.infrastructure;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

interface JpaMediaAssets
    extends JpaRepository<MediaAssetEntity, UUID>, JpaSpecificationExecutor<MediaAssetEntity> {}
