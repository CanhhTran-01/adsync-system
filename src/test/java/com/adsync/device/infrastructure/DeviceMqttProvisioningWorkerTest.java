package com.adsync.device.infrastructure;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DeviceMqttProvisioningWorkerTest {
  private final JpaDevices devices = mock(JpaDevices.class);
  private final DeviceMqttProvisioning provisioning = mock(DeviceMqttProvisioning.class);
  private final DeviceMqttProvisioningWorker worker =
      new DeviceMqttProvisioningWorker(devices, provisioning);

  @Test
  void continuesToTheNextDeviceWhenProvisioningThrows() {
    UUID first = UUID.randomUUID();
    UUID second = UUID.randomUUID();
    when(devices.findPendingMqttProvisioningIds(any(Instant.class), eq(10)))
        .thenReturn(List.of(first, second));
    when(provisioning.provision(eq(first), any(Instant.class)))
        .thenThrow(new IllegalStateException("test error"));

    worker.provisionPendingDevices();

    var order = inOrder(devices, provisioning);
    order.verify(devices).findPendingMqttProvisioningIds(any(Instant.class), eq(10));
    order.verify(provisioning).provision(eq(first), any(Instant.class));
    order.verify(provisioning).provision(eq(second), any(Instant.class));
  }

  @Test
  void skipsProvisioningWhenNoDeviceIsDue() {
    when(devices.findPendingMqttProvisioningIds(any(Instant.class), eq(10))).thenReturn(List.of());

    worker.provisionPendingDevices();

    verifyNoInteractions(provisioning);
  }
}
