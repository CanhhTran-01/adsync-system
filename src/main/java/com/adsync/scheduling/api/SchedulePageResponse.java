package com.adsync.scheduling.api;

import com.adsync.scheduling.domain.ScheduleVersion;
import com.adsync.scheduling.domain.ScheduleVersion.Status;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;

record SchedulePageResponse(
    List<Item> items, int page, int size, long totalElements, int totalPages) {
  static SchedulePageResponse from(Page<ScheduleVersion> results) {
    return new SchedulePageResponse(
        results.map(Item::from).getContent(),
        results.getNumber(),
        results.getSize(),
        results.getTotalElements(),
        results.getTotalPages());
  }

  record Item(
      UUID scheduleVersionId,
      int versionNumber,
      Status status,
      String solverScore,
      UUID createdBy,
      Instant createdAt) {
    private static Item from(ScheduleVersion version) {
      return new Item(
          version.id(),
          version.versionNumber(),
          version.status(),
          version.solverScore(),
          version.createdBy(),
          version.createdAt());
    }
  }
}
