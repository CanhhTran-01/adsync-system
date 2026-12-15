package com.adsync.device.infrastructure;

import com.adsync.device.application.Devices;
import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.ApprovalStatus;
import com.adsync.device.domain.Device.Heartbeat;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
class DevicePersistence implements Devices {
  private final JpaDevices devices;

  @Override
  public boolean addCatalogDevice(Device device) {
    return devices.insertCatalogDevice(
            device.id(), device.code(), device.name(), device.createdAt())
        == 1;
  }

  @Override
  public boolean saveApiTokenHashIfMissing(UUID deviceId, byte[] tokenHash, Instant now) {
    return devices.saveDeviceApiTokenHashIfMissing(deviceId, tokenHash, now) == 1;
  }

  @Override
  public Optional<UUID> findDeviceIdByApiTokenHash(byte[] tokenHash) {
    return devices.findDeviceIdByApiTokenHash(tokenHash);
  }

  @Override
  public void reserveAvailable(UUID deviceId, UUID operatorId, Instant now) {
    devices.reserveAvailable(deviceId, operatorId, now);
  }

  @Override
  public void reviewPending(
      List<UUID> ids, ApprovalStatus decision, UUID reviewerId, Instant reviewedAt) {
    devices.reviewPending(ids, decision.name(), reviewerId, reviewedAt);
  }

  @Override
  public Optional<Device> find(UUID id) {
    return devices.findById(id).map(DeviceEntity::toDomain);
  }

  @Override
  public List<Device> findAllById(List<UUID> ids) {
    return devices.findAllById(ids).stream().map(DeviceEntity::toDomain).toList();
  }

  @Override
  public Optional<Device> findForUpdate(UUID id) {
    return devices.lockById(id).map(DeviceEntity::toDomain);
  }

  @Override
  public Page<Device> list(ApprovalStatus approvalStatus, Pageable page) {
    var results =
        approvalStatus == null
            ? devices.findAll(page)
            : devices.findAllByApprovalStatus(approvalStatus, page);
    return results.map(DeviceEntity::toDomain);
  }

  @Override
  public Page<Device> listForOperator(
      UUID operatorId, ApprovalStatus approvalStatus, Pageable page) {
    var results =
        approvalStatus == null
            ? devices.findAllByOperatorUserId(operatorId, page)
            : devices.findAllByOperatorUserIdAndApprovalStatus(operatorId, approvalStatus, page);
    return results.map(DeviceEntity::toDomain);
  }

  @Override
  public Page<Device> listAvailable(Pageable page) {
    return devices
        .findAllByOperatorUserIdIsNullAndApprovalStatus(ApprovalStatus.APPROVED, page)
        .map(DeviceEntity::toDomain);
  }

  @Override
  @Transactional
  public void recordHeartbeat(Heartbeat heartbeat, Instant receivedAt) {
    devices.recordHeartbeat(
        heartbeat.deviceId(), heartbeat.sentAt(), heartbeat.softwareVersion(), receivedAt);
  }
}
