package com.adsync.scheduling.infrastructure;

import com.adsync.scheduling.application.ScheduleDrafts;
import com.adsync.scheduling.domain.SchedulePlan;
import com.adsync.scheduling.domain.ScheduleVersion;
import com.adsync.scheduling.domain.ScheduleVersion.Detail;
import com.adsync.scheduling.domain.ScheduleVersion.Entry;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
class ScheduleDraftPersistence implements ScheduleDrafts {
  private final EntityManager entityManager;

  @Override
  @Transactional
  public Detail create(
      UUID createdBy, Instant createdAt, String score, List<SchedulePlan.Entry> slots) {
    Number nextVersion =
        (Number)
            entityManager
                .createNativeQuery("select nextval('schedule_version_number_seq')")
                .getSingleResult();
    int versionNumber = nextVersion.intValue();
    var version =
        new ScheduleVersion(
            UUID.randomUUID(),
            versionNumber,
            ScheduleVersion.Status.DRAFT,
            score,
            createdBy,
            createdAt,
            null,
            null);
    var versionEntity = new ScheduleVersionEntity(version);
    entityManager.persist(versionEntity);

    List<Entry> entries = slots.stream().map(Entry::planned).toList();
    entries.forEach(entry -> entityManager.persist(new ScheduleEntryEntity(versionEntity, entry)));
    return new Detail(version, entries);
  }
}
