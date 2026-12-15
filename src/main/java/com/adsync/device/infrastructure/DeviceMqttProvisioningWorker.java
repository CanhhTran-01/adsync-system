package com.adsync.device.infrastructure;

import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;

@Slf4j
@RequiredArgsConstructor
class DeviceMqttProvisioningWorker {
  private static final int BATCH_SIZE = 10;
  private final JpaDevices devices;
  private final DeviceMqttProvisioning provisioning;

  @Scheduled(fixedDelay = 5_000, scheduler = DeviceMqttProvisioningConfiguration.SCHEDULER_NAME)
  void provisionPendingDevices() {
    for (var deviceId : devices.findPendingMqttProvisioningIds(Instant.now(), BATCH_SIZE)) {
      if (Thread.currentThread().isInterrupted()) {
        return;
      }
      try {
        provisioning.provision(deviceId, Instant.now());
      } catch (RuntimeException error) {
        // Lỗi xử lý một thiết bị không làm gián đoạn các thiết bị còn lại trong lô.
        log.warn(
            "Lỗi cấp tài khoản MQTT cho thiết bị {}: {}",
            deviceId,
            error.getClass().getSimpleName());
      }
    }
  }
}
