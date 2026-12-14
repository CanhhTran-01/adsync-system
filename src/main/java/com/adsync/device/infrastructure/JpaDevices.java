package com.adsync.device.infrastructure;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface JpaDevices extends JpaRepository<DeviceEntity, UUID> {
  Page<DeviceEntity> findAllByOperatorUserId(UUID operatorId, Pageable page);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select d from DeviceEntity d where d.id = :id")
  Optional<DeviceEntity> lockById(UUID id);

  @Modifying
  @Query(
      value =
          """
      insert into devices (id, device_code, name, operator_user_id, status, created_at, updated_at)
      values (:id, :code, :name, :operatorId, 'OFFLINE', :now, :now)
      on conflict (device_code) do nothing
      """,
      nativeQuery = true)
  int register(UUID id, String code, String name, UUID operatorId, Instant now);

  @Modifying(clearAutomatically = true)
  @Query(
      value =
          """
      update devices set operator_user_id = :operatorId, updated_at = :now where id = :id
      """,
      nativeQuery = true)
  void assignOperator(UUID id, UUID operatorId, Instant now);

  @Modifying
  @Query(
      value =
          """
      update devices set status = 'ONLINE', last_heartbeat_at = :sentAt,
        last_seen_at = :now, updated_at = :now, software_version = :softwareVersion
      where id = :id and (last_heartbeat_at is null or last_heartbeat_at < :sentAt)
      """,
      nativeQuery = true)
  void recordHeartbeat(UUID id, Instant sentAt, String softwareVersion, Instant now);
}
