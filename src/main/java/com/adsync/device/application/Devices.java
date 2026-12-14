package com.adsync.device.application;

import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.Heartbeat;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface Devices {
  boolean register(Device device);

  Optional<Device> find(UUID id);

  Optional<Device> findForUpdate(UUID id);

  Page<Device> list(Pageable page);

  Page<Device> listForOperator(UUID operatorId, Pageable page);

  void assignOperator(UUID id, UUID operatorId, Instant now);

  void recordHeartbeat(Heartbeat heartbeat, Instant receivedAt);
}
