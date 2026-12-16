package com.adsync.scheduling.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.adsync.scheduling.domain.ScheduleVersion;
import com.adsync.scheduling.domain.ScheduleVersion.Status;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ScheduleLifecyclePersistenceTest {
  @Test
  void locksTheOwnedVersionAndStoresItsLifecycleTimestamps() {
    var versions = mock(JpaScheduleVersions.class);
    var entityManager = mock(EntityManager.class);
    var persistence = new ScheduleLifecyclePersistence(versions, entityManager);
    var draft =
        new ScheduleVersion(
            UUID.randomUUID(),
            2,
            Status.DRAFT,
            "0hard/0soft",
            UUID.randomUUID(),
            Instant.EPOCH,
            null,
            null);
    var entity = new ScheduleVersionEntity(draft);
    when(versions.lockOwnedVersion(draft.id(), draft.createdBy())).thenReturn(Optional.of(entity));
    when(entityManager.getReference(ScheduleVersionEntity.class, draft.id())).thenReturn(entity);

    assertThat(persistence.findOwnedForUpdate(draft.id(), draft.createdBy())).contains(draft);
    var approved = draft.approved(Instant.EPOCH.plusSeconds(10));
    persistence.save(approved);

    assertThat(entity.toDomain()).isEqualTo(approved);

    var published = approved.published(Instant.EPOCH.plusSeconds(120));
    persistence.save(published);

    assertThat(entity.toDomain()).isEqualTo(published);
  }
}
