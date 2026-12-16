package com.adsync.scheduling.infrastructure;

import com.adsync.device.application.PlaybackScheduleEntries;
import com.adsync.device.domain.PlaybackEvent.ScheduleReference;
import com.adsync.scheduling.application.ScheduleQueries;
import com.adsync.scheduling.domain.ScheduleVersion;
import com.adsync.scheduling.domain.ScheduleVersion.Detail;
import com.adsync.scheduling.infrastructure.JpaScheduleVersions.DetailRow;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class ScheduleQueryPersistence implements ScheduleQueries, PlaybackScheduleEntries {
  private final JpaScheduleVersions versions;

  @Override
  public Optional<ScheduleReference> findPublishedEntry(UUID deviceId, UUID entryId) {
    return versions
        .lockPublishedEntry(deviceId, entryId)
        .map(ScheduleEntryEntity::toDomain)
        .map(entry -> new ScheduleReference(entry.id(), entry.campaignId(), entry.mediaId()));
  }

  @Override
  public Page<ScheduleVersion> listForOwner(UUID ownerId, Pageable page) {
    return versions.findAllByCreatedBy(ownerId, page).map(ScheduleVersionEntity::toDomain);
  }

  @Override
  public Optional<Detail> findOwnedDetail(UUID versionId, UUID ownerId) {
    // Đọc phiên bản và các lượt phát trong cùng truy vấn để lấy dữ liệu nhất quán với lần dọn lịch.
    var rows = versions.findOwnedDetailRows(versionId, ownerId);
    if (rows.isEmpty()) {
      return Optional.empty();
    }
    var entries =
        rows.stream()
            .map(DetailRow::entry)
            .filter(Objects::nonNull)
            .map(ScheduleEntryEntity::toDomain)
            .toList();
    return Optional.of(new Detail(rows.getFirst().version().toDomain(), entries));
  }
}
