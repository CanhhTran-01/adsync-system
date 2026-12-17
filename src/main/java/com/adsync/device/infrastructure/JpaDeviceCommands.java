package com.adsync.device.infrastructure;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface JpaDeviceCommands extends JpaRepository<DeviceCommandEntity, UUID> {
  Optional<DeviceCommandEntity> findByDeviceIdAndId(UUID deviceId, UUID id);

  @Query(
      value =
          """
          select device_id as "deviceId", id as "commandId"
          from device_commands
          where command_type = 'PUBLISH_SCHEDULE' and payload ->> 'scheduleVersionId' = :versionId
          """,
      nativeQuery = true)
  List<PublicationRow> findPublications(String versionId);

  interface PublicationRow {
    UUID getDeviceId();

    UUID getCommandId();
  }

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select c from DeviceCommandEntity c where c.deviceId = :deviceId and c.id = :id")
  Optional<DeviceCommandEntity> lockByDeviceIdAndId(UUID deviceId, UUID id);

  @Query(
      value =
          """
      select c.* from device_commands c join devices d on d.id = c.device_id
      where d.operator_user_id is not null and d.assignment_version = c.assignment_version
        and c.status in ('PENDING', 'SENT') and c.next_attempt_at <= :now
        and c.expires_at > :now and c.attempt_count < :maxAttempts
      order by c.next_attempt_at, c.id limit 1 for update of c skip locked
      """,
      nativeQuery = true)
  Optional<DeviceCommandEntity> lockNext(Instant now, int maxAttempts);

  @Modifying
  @Query(
      value =
          """
      update device_commands
      set status = case when expires_at <= :now then 'EXPIRED' else 'FAILED' end,
          last_error = case when expires_at <= :now then 'COMMAND_EXPIRED' else 'ACK_TIMEOUT' end,
          updated_at = :now
      where status in ('PENDING', 'SENT')
        and (expires_at <= :now or (attempt_count >= :maxAttempts and next_attempt_at <= :now))
      """,
      nativeQuery = true)
  void expireOrFail(Instant now, int maxAttempts);

  @Modifying
  @Query(
      value =
          """
      update device_commands
      set status = 'FAILED', last_error = 'DEVICE_UNASSIGNED', updated_at = :now
      where device_id = :deviceId and status in ('PENDING', 'SENT')
      """,
      nativeQuery = true)
  void cancelActive(UUID deviceId, Instant now);
}
