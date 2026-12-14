package com.adsync.device.infrastructure;

import com.adsync.device.domain.Device.ApprovalStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface JpaDevices extends JpaRepository<DeviceEntity, UUID> {
  Page<DeviceEntity> findAllByApprovalStatus(ApprovalStatus approvalStatus, Pageable page);

  Page<DeviceEntity> findAllByOperatorUserId(UUID operatorId, Pageable page);

  Page<DeviceEntity> findAllByOperatorUserIdAndApprovalStatus(
      UUID operatorId, ApprovalStatus approvalStatus, Pageable page);

  Page<DeviceEntity> findAllByOperatorUserIdIsNullAndApprovalStatus(
      ApprovalStatus approvalStatus, Pageable page);

  @Query(
      value =
          """
      select id
      from devices
      where approval_status = 'APPROVED'
        and operator_user_id is not null
        and mqtt_provisioning_status = 'PENDING'
      order by reviewed_at nulls last, id
      limit :batchSize
      """,
      nativeQuery = true)
  List<UUID> findPendingMqttProvisioningIds(int batchSize);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select d from DeviceEntity d where d.id = :id")
  Optional<DeviceEntity> lockById(UUID id);

  @Modifying
  @Query(
      value =
          """
      insert into devices (id, device_code, name, approval_status, status, created_at, updated_at)
      values (:id, :code, :name, 'APPROVED', 'OFFLINE', :now, :now)
      on conflict (device_code) do nothing
      """,
      nativeQuery = true)
  int insertCatalogDevice(UUID id, String code, String name, Instant now);

  @Modifying(clearAutomatically = true)
  @Query(
      value =
          """
      update devices
      set operator_user_id = :operatorId, approval_status = 'PENDING',
        reviewed_by = null, reviewed_at = null, updated_at = :now
      where id = :deviceId and operator_user_id is null and approval_status = 'APPROVED'
      """,
      nativeQuery = true)
  void reserveAvailable(UUID deviceId, UUID operatorId, Instant now);

  @Modifying(clearAutomatically = true)
  @Query(
      value =
          """
      update devices
      set approval_status = :decision, reviewed_by = :reviewerId,
        reviewed_at = :reviewedAt, updated_at = :reviewedAt,
        mqtt_provisioning_status = case
          when :decision = 'APPROVED' then 'PENDING'
          else mqtt_provisioning_status
        end
      where id in (:ids) and approval_status = 'PENDING'
      """,
      nativeQuery = true)
  void reviewPending(List<UUID> ids, String decision, UUID reviewerId, Instant reviewedAt);

  @Modifying
  @Query(
      value =
          """
      update devices set status = 'ONLINE', last_heartbeat_at = :sentAt,
        last_seen_at = :now, updated_at = :now, software_version = :softwareVersion
      where id = :id and approval_status = 'APPROVED'
        and (last_heartbeat_at is null or last_heartbeat_at < :sentAt)
      """,
      nativeQuery = true)
  void recordHeartbeat(UUID id, Instant sentAt, String softwareVersion, Instant now);
}
