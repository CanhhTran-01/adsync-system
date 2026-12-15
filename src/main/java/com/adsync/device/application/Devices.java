package com.adsync.device.application;

import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.ApprovalStatus;
import com.adsync.device.domain.Device.Heartbeat;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface Devices {
  boolean addCatalogDevice(Device device);

  boolean saveApiTokenHashIfMissing(UUID deviceId, byte[] tokenHash, Instant now);

  Optional<UUID> findDeviceIdByApiTokenHash(byte[] tokenHash);

  void reserveAvailable(UUID deviceId, UUID operatorId, Instant now);

  void reviewPending(List<UUID> ids, ApprovalStatus decision, UUID reviewerId, Instant reviewedAt);

  Optional<Device> find(UUID id);

  List<Device> findAllById(List<UUID> ids);

  Optional<Device> findForUpdate(UUID id);

  Page<Device> list(ApprovalStatus approvalStatus, Pageable page);

  Page<Device> listForOperator(UUID operatorId, ApprovalStatus approvalStatus, Pageable page);

  Page<Device> listAvailable(Pageable page);

  void recordHeartbeat(Heartbeat heartbeat, Instant receivedAt);
}
