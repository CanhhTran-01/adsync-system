package com.adsync.device.application;

import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.Heartbeat;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface Devices {
  boolean addCatalogDevice(Device device);

  void updateCatalogMetadata(UUID deviceId, String code, String name, Instant now);

  boolean saveApiTokenHash(UUID deviceId, byte[] tokenHash, Instant now);

  Optional<UUID> findDeviceIdByApiTokenHash(byte[] tokenHash);

  void assignIfUnassigned(UUID deviceId, UUID operatorId, Instant now);

  void releaseAssignment(UUID deviceId, Instant now);

  Optional<Device> find(UUID id);

  List<Device> findAllById(List<UUID> ids);

  Optional<Device> findForUpdate(UUID id);

  Page<Device> list(Pageable page);

  Page<Device> listForOperator(UUID operatorId, Pageable page);

  void recordHeartbeat(Heartbeat heartbeat, Instant receivedAt);
}
