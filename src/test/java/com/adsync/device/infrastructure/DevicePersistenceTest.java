package com.adsync.device.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.MqttProvisioning;
import com.adsync.device.domain.Device.MqttProvisioningStatus;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

class DevicePersistenceTest {
  @Test
  void passesDeviceAndOperatorIdsToAssignmentQuery() {
    var repository = mock(JpaDevices.class);
    var persistence = new DevicePersistence(repository);
    var id = UUID.randomUUID();
    var operatorId = UUID.randomUUID();
    var now = Instant.parse("2026-12-15T01:00:00Z");
    persistence.assignIfUnassigned(id, operatorId, now);

    verify(repository).assignIfUnassigned(id, operatorId, now);
  }

  @Test
  void pagesTheFullCatalogForAdministrators() {
    var repository = mock(JpaDevices.class);
    var page = PageRequest.of(1, 20);
    when(repository.findAll(page)).thenReturn(Page.empty(page));

    assertThat(new DevicePersistence(repository).list(page).getPageable()).isEqualTo(page);
  }

  @Test
  void filtersByOperatorBeforePaging() {
    var repository = mock(JpaDevices.class);
    var operatorId = UUID.randomUUID();
    var page = PageRequest.of(1, 20);
    when(repository.findAllByOperatorUserId(operatorId, page)).thenReturn(Page.empty(page));

    assertThat(new DevicePersistence(repository).listForOperator(operatorId, page).getPageable())
        .isEqualTo(page);
  }

  @Test
  void readsMqttProvisioningStatusAndTimestamp() {
    var repository = mock(JpaDevices.class);
    var id = UUID.randomUUID();
    var provisionedAt = Instant.parse("2026-12-15T01:00:00Z");
    var entity = new DeviceEntity();
    ReflectionTestUtils.setField(entity, "id", id);
    ReflectionTestUtils.setField(
        entity, "mqttProvisioningStatus", MqttProvisioningStatus.PROVISIONED);
    ReflectionTestUtils.setField(entity, "mqttProvisionedAt", provisionedAt);
    when(repository.findById(id)).thenReturn(Optional.of(entity));

    assertThat(new DevicePersistence(repository).find(id).map(Device::mqttProvisioning))
        .contains(new MqttProvisioning(MqttProvisioningStatus.PROVISIONED, provisionedAt));
  }
}
