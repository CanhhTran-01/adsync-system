package com.adsync.scheduling.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.adsync.scheduling.domain.SchedulePlan;
import com.adsync.scheduling.domain.SchedulePlan.Playback;
import com.adsync.scheduling.domain.SchedulePlan.Window;
import com.adsync.scheduling.domain.ScheduleVersion;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ScheduleDraftPersistenceTest {
  @Test
  void createsADraftWithTheDatabaseVersionNumberAndPersistsItsPlayback() {
    var entityManager = mock(EntityManager.class);
    var sequence = mock(Query.class);
    when(entityManager.createNativeQuery("select nextval('schedule_version_number_seq')"))
        .thenReturn(sequence);
    when(sequence.getSingleResult()).thenReturn(42L);
    var persistence = new ScheduleDraftPersistence(entityManager);
    var creator = UUID.randomUUID();
    var start = Instant.parse("2026-12-16T10:00:00Z");
    var end = start.plusSeconds(10);
    var playback =
        new Playback(
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            UUID.randomUUID(),
            new Window(start, end),
            10,
            1);

    var saved =
        persistence.create(
            creator, start, "0hard/0soft", List.of(new SchedulePlan.Entry(playback, start, end)));

    assertThat(saved.version().id()).isNotNull();
    assertThat(saved.version().versionNumber()).isEqualTo(42);
    assertThat(saved.version().status()).isEqualTo(ScheduleVersion.Status.DRAFT);
    assertThat(saved.version().solverScore()).isEqualTo("0hard/0soft");
    assertThat(saved.version().createdBy()).isEqualTo(creator);
    assertThat(saved.entries())
        .singleElement()
        .satisfies(
            entry -> {
              assertThat(entry.id()).isNotNull();
              assertThat(entry.status()).isEqualTo(ScheduleVersion.EntryStatus.PLANNED);
              assertThat(entry.deviceId()).isEqualTo(playback.deviceId());
              assertThat(entry.campaignId()).isEqualTo(playback.campaignId());
              assertThat(entry.playlistId()).isEqualTo(playback.playlistId());
              assertThat(entry.mediaId()).isEqualTo(playback.mediaId());
              assertThat(entry.startAt()).isEqualTo(start);
              assertThat(entry.endAt()).isEqualTo(end);
            });
    var calls = inOrder(entityManager, sequence);
    calls.verify(entityManager).createNativeQuery("select nextval('schedule_version_number_seq')");
    calls.verify(sequence).getSingleResult();
    calls.verify(entityManager).persist(any(ScheduleVersionEntity.class));
    calls.verify(entityManager).persist(any(ScheduleEntryEntity.class));
  }
}
