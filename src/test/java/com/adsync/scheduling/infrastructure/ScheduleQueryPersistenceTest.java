package com.adsync.scheduling.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.adsync.scheduling.domain.ScheduleVersion;
import com.adsync.scheduling.domain.ScheduleVersion.Detail;
import com.adsync.scheduling.domain.ScheduleVersion.Entry;
import com.adsync.scheduling.domain.ScheduleVersion.EntryStatus;
import com.adsync.scheduling.domain.ScheduleVersion.Status;
import com.adsync.scheduling.infrastructure.JpaScheduleVersions.DetailRow;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

class ScheduleQueryPersistenceTest {
  private final JpaScheduleVersions versions = mock(JpaScheduleVersions.class);
  private final ScheduleQueryPersistence persistence = new ScheduleQueryPersistence(versions);
  private final ScheduleVersion version =
      new ScheduleVersion(
          UUID.randomUUID(), 9, Status.DRAFT, null, UUID.randomUUID(), Instant.EPOCH, null, null);
  private final ScheduleVersionEntity entity = new ScheduleVersionEntity(version);

  @Test
  void loadsOneOwnerPageAndMapsTheStoredVersionMetadata() {
    var page = PageRequest.of(1, 1, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
    when(versions.findAllByCreatedBy(version.createdBy(), page))
        .thenReturn(new PageImpl<>(List.of(entity), page, 3));

    var result = persistence.listForOwner(version.createdBy(), page);

    assertThat(result.getContent()).containsExactly(version);
    assertThat(result.getPageable()).isEqualTo(page);
    assertThat(result.getTotalElements()).isEqualTo(3);
    assertThat(result.getTotalPages()).isEqualTo(3);
  }

  @Test
  void mapsSavedEntriesInQueryOrder() {
    var first = entry(Instant.EPOCH);
    var second = entry(Instant.EPOCH.plusSeconds(30));
    when(versions.findOwnedDetailRows(version.id(), version.createdBy()))
        .thenReturn(
            List.of(
                new DetailRow(entity, new ScheduleEntryEntity(entity, first)),
                new DetailRow(entity, new ScheduleEntryEntity(entity, second))));

    assertThat(persistence.findOwnedDetail(version.id(), version.createdBy()))
        .contains(new Detail(version, List.of(first, second)));
  }

  @Test
  void distinguishesAnEmptyScheduleFromAnUnavailableVersion() {
    when(versions.findOwnedDetailRows(version.id(), version.createdBy()))
        .thenReturn(List.of(new DetailRow(entity, null)));

    assertThat(persistence.findOwnedDetail(version.id(), version.createdBy()))
        .contains(new Detail(version, List.of()));
    assertThat(persistence.findOwnedDetail(version.id(), UUID.randomUUID())).isEmpty();
  }

  private static Entry entry(Instant start) {
    return new Entry(
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        start,
        start.plusSeconds(10),
        EntryStatus.PLANNED);
  }
}
