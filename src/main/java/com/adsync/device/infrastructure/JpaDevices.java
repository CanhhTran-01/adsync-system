package com.adsync.device.infrastructure;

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
  Page<DeviceEntity> findAllByOperatorUserId(UUID operatorId, Pageable page);

  @Query(
      value =
          """
      select id
      from devices
      where operator_user_id is not null
        and mqtt_provisioning_status = 'PENDING'
        and (mqtt_provisioning_next_attempt_at is null or mqtt_provisioning_next_attempt_at <= :now)
      order by updated_at, id
      limit :batchSize
      """,
      nativeQuery = true)
  List<UUID> findPendingMqttProvisioningIds(Instant now, int batchSize);

  // Tăng số lượt thử và dời lịch cùng lúc để hai lượt chạy không lấy cùng một thiết bị.
  @Modifying
  @Query(
      value =
          """
      update devices
      set mqtt_provisioning_attempt_count = mqtt_provisioning_attempt_count + 1,
        mqtt_provisioning_next_attempt_at = :nextAttemptAt, updated_at = :now
      where id = :deviceId
        and operator_user_id is not null
        and mqtt_provisioning_status = 'PENDING'
        and mqtt_provisioning_attempt_count < :maxAttempts
        and (mqtt_provisioning_next_attempt_at is null or mqtt_provisioning_next_attempt_at <= :now)
        and cast(:nextAttemptAt as timestamptz) > cast(:now as timestamptz)
      """,
      nativeQuery = true)
  int claimMqttProvisioningAttempt(
      UUID deviceId, Instant now, Instant nextAttemptAt, int maxAttempts);

  @Query(
      value =
          """
      select mqtt_password_ciphertext
      from devices
      where id = :deviceId
        and operator_user_id is not null
        and mqtt_provisioning_status = 'PENDING'
        and mqtt_password_ciphertext is not null
      """,
      nativeQuery = true)
  Optional<byte[]> findPendingMqttPasswordCiphertext(UUID deviceId);

  @Query(
      value =
          """
      select mqtt_password_ciphertext
      from devices
      where id = :deviceId
        and mqtt_provisioning_status = 'PROVISIONED'
        and octet_length(mqtt_password_ciphertext) > 0
      """,
      nativeQuery = true)
  Optional<byte[]> findProvisionedMqttPasswordCiphertext(UUID deviceId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select d from DeviceEntity d where d.id = :id")
  Optional<DeviceEntity> lockById(UUID id);

  @Modifying
  @Query(
      value =
          """
      insert into devices (id, device_code, name, status, created_at, updated_at)
      values (:id, :code, :name, 'OFFLINE', :now, :now)
      on conflict (device_code) do nothing
      """,
      nativeQuery = true)
  int insertCatalogDevice(UUID id, String code, String name, Instant now);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      value =
          """
      update devices
      set device_code = :code, name = :name, updated_at = :now
      where id = :deviceId
      """,
      nativeQuery = true)
  void updateCatalogMetadata(UUID deviceId, String code, String name, Instant now);

  @Modifying
  @Query(
      value =
          """
      update devices
      set device_api_token_hash = :tokenHash, updated_at = :now
      where id = :deviceId
        and octet_length(cast(:tokenHash as bytea)) = 32
      """,
      nativeQuery = true)
  int saveDeviceApiTokenHash(UUID deviceId, byte[] tokenHash, Instant now);

  @Query(
      value = "select id from devices where device_api_token_hash = cast(:tokenHash as bytea)",
      nativeQuery = true)
  Optional<UUID> findDeviceIdByApiTokenHash(byte[] tokenHash);

  // Giữ tài khoản MQTT đã cấp và xếp hàng cấp cho thiết bị còn lại.
  @Modifying(clearAutomatically = true)
  @Query(
      value =
          """
      update devices
      set operator_user_id = :operatorId,
        mqtt_provisioning_status = case
          when mqtt_provisioning_status = 'PROVISIONED' then 'PROVISIONED' else 'PENDING' end,
        updated_at = :now
      where id = :deviceId and operator_user_id is null
      """,
      nativeQuery = true)
  void assignIfUnassigned(UUID deviceId, UUID operatorId, Instant now);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query(
      value =
          """
      update devices
      set operator_user_id = null,
        assignment_version = assignment_version + 1,
        mqtt_provisioning_status = case
          when mqtt_provisioning_status = 'PROVISIONED' then 'PROVISIONED' else 'NOT_REQUESTED' end,
        mqtt_provisioning_attempt_count = 0,
        mqtt_provisioning_next_attempt_at = null,
        updated_at = :now
      where id = :deviceId and operator_user_id is not null
      """,
      nativeQuery = true)
  void releaseAssignment(UUID deviceId, Instant now);

  // Chỉ ghi bản mã lần đầu để các lần thử lại dùng cùng mật khẩu.
  @Modifying
  @Query(
      value =
          """
      update devices
      set mqtt_password_ciphertext = :ciphertext, updated_at = :now
      where id = :deviceId
        and operator_user_id is not null
        and mqtt_provisioning_status = 'PENDING'
        and mqtt_password_ciphertext is null
        and octet_length(cast(:ciphertext as bytea)) > 0
      """,
      nativeQuery = true)
  int savePendingMqttPasswordIfMissing(UUID deviceId, byte[] ciphertext, Instant now);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      value =
          """
      update devices
      set mqtt_provisioning_status = 'PROVISIONED',
        mqtt_provisioned_at = :provisionedAt, mqtt_provisioning_next_attempt_at = null,
        updated_at = :provisionedAt
      where id = :deviceId
        and operator_user_id is not null
        and mqtt_provisioning_status = 'PENDING'
        and octet_length(mqtt_password_ciphertext) > 0
      """,
      nativeQuery = true)
  int markMqttProvisioned(UUID deviceId, Instant provisionedAt);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      value =
          """
      update devices
      set mqtt_provisioning_status = 'FAILED',
        mqtt_provisioning_next_attempt_at = null, updated_at = :failedAt
      where id = :deviceId
        and operator_user_id is not null
        and mqtt_provisioning_status = 'PENDING'
      """,
      nativeQuery = true)
  int markMqttProvisioningFailed(UUID deviceId, Instant failedAt);

  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      value =
          """
      update devices
      set mqtt_provisioning_status = 'FAILED',
        mqtt_provisioning_next_attempt_at = null, updated_at = :now
      where id = :deviceId
        and operator_user_id is not null
        and mqtt_provisioning_status = 'PENDING'
        and mqtt_provisioning_attempt_count >= :maxAttempts
        and (mqtt_provisioning_next_attempt_at is null or mqtt_provisioning_next_attempt_at <= :now)
      """,
      nativeQuery = true)
  int markMqttProvisioningExhausted(UUID deviceId, Instant now, int maxAttempts);

  @Modifying
  @Query(
      value =
          """
      update devices set status = 'ONLINE', last_heartbeat_at = :sentAt,
        last_seen_at = :now, updated_at = :now, software_version = :softwareVersion
      where id = :id
        and (last_heartbeat_at is null or last_heartbeat_at < :sentAt)
      """,
      nativeQuery = true)
  void recordHeartbeat(UUID id, Instant sentAt, String softwareVersion, Instant now);
}
