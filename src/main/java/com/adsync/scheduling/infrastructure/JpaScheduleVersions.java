package com.adsync.scheduling.infrastructure;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

interface JpaScheduleVersions extends Repository<ScheduleVersionEntity, UUID> {
  Page<ScheduleVersionEntity> findAllByCreatedBy(UUID createdBy, Pageable page);

  @Query(
      """
      select new com.adsync.scheduling.infrastructure.JpaScheduleVersions$DetailRow(v, e)
      from ScheduleVersionEntity v
      left join ScheduleEntryEntity e on e.scheduleVersion = v
      where v.id = :versionId and v.createdBy = :ownerId
      order by e.startAt, e.deviceId, e.id
      """)
  List<DetailRow> findOwnedDetailRows(
      @Param("versionId") UUID versionId, @Param("ownerId") UUID ownerId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select v from ScheduleVersionEntity v where v.id = :versionId and v.createdBy = :ownerId")
  Optional<ScheduleVersionEntity> lockOwnedVersion(
      @Param("versionId") UUID versionId, @Param("ownerId") UUID ownerId);

  @Query(
      value =
          """
          SELECT v.*
          FROM schedule_versions v
          WHERE EXISTS (
              SELECT 1 FROM schedule_entries e
              WHERE e.schedule_version_id = v.id AND e.campaign_id = :campaignId
          )
          ORDER BY v.id
          FOR UPDATE OF v
          """,
      nativeQuery = true)
  List<ScheduleVersionEntity> lockReferencingCampaign(@Param("campaignId") UUID campaignId);

  @Query(
      value =
          """
          select e.*
          from schedule_entries e
          join schedule_versions v on v.id = e.schedule_version_id
          where e.id = :entryId and e.device_id = :deviceId
            and v.status in ('PUBLISHED', 'SUPERSEDED')
          for key share of e
          """,
      nativeQuery = true)
  Optional<ScheduleEntryEntity> lockPublishedEntry(UUID deviceId, UUID entryId);

  record DetailRow(ScheduleVersionEntity version, ScheduleEntryEntity entry) {}
}
