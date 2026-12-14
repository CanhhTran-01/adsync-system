package com.adsync.device.infrastructure;

import com.adsync.device.application.Devices;
import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.Heartbeat;
import java.time.Instant;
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
  @Transactional
  public boolean register(Device device) {
    return devices.register(
            device.id(), device.code(), device.name(), device.operatorUserId(), device.createdAt())
        == 1;
  }

  @Override
  public Optional<Device> find(UUID id) {
    return devices.findById(id).map(DeviceEntity::toDomain);
  }

  @Override
  public Optional<Device> findForUpdate(UUID id) {
    return devices.lockById(id).map(DeviceEntity::toDomain);
  }

  @Override
  public Page<Device> list(Pageable page) {
    return devices.findAll(page).map(DeviceEntity::toDomain);
  }

  @Override
  public Page<Device> listForOperator(UUID operatorId, Pageable page) {
    return devices.findAllByOperatorUserId(operatorId, page).map(DeviceEntity::toDomain);
  }

  @Override
  public void assignOperator(UUID id, UUID operatorId, Instant now) {
    devices.assignOperator(id, operatorId, now);
  }

  @Override
  @Transactional
  public void recordHeartbeat(Heartbeat heartbeat, Instant receivedAt) {
    devices.recordHeartbeat(
        heartbeat.deviceId(), heartbeat.sentAt(), heartbeat.softwareVersion(), receivedAt);
  }
}
