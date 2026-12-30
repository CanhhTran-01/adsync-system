package com.adsync.device.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.adsync.device.api.DeviceController.AssignDevice;
import com.adsync.device.api.DeviceController.DeviceApiTokenResponse;
import com.adsync.device.application.DevicePlayback;
import com.adsync.device.application.DeviceService;
import com.adsync.device.application.DeviceTelemetry;
import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.CatalogMetadataChanges;
import com.adsync.device.domain.Device.Command;
import com.adsync.device.domain.Device.CommandStatus;
import com.adsync.device.domain.Device.MqttProvisioning;
import com.adsync.device.domain.Device.MqttProvisioningStatus;
import com.adsync.device.domain.Device.PublishSchedule;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import jakarta.validation.Validation;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpStatus;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

class DeviceControllerTest {
  private final DeviceService devices = mock(DeviceService.class);
  private final DevicePlayback playback = mock(DevicePlayback.class);
  private final DeviceController controller =
      new DeviceController(devices, mock(DeviceTelemetry.class), playback);
  private final CurrentUser admin =
      new CurrentUser(UUID.randomUUID(), "admin@example.test", "Admin", Role.ADMIN);
  private final CurrentUser user =
      new CurrentUser(UUID.randomUUID(), "user@example.test", "User", Role.USER);
  private final JsonMapper json = new JsonMapper();

  @Test
  void passesPartialMetadataAndReturnsTheUpdatedDevice() {
    Device device = deviceWithProvisioningStatus(MqttProvisioningStatus.PROVISIONED);
    var request = json.readValue("{\"deviceCode\":\"ENTRY-01\"}", UpdateCatalogDeviceRequest.class);
    var changes = new CatalogMetadataChanges("ENTRY-01", null);
    when(devices.updateCatalogMetadata(admin, device.id(), changes))
        .thenReturn(device.withCatalogMetadata("entry-01", device.name()));

    var response = controller.updateCatalogMetadata(admin, device.id(), request);

    assertThat(response.deviceId()).isEqualTo(device.id());
    assertThat(response.deviceCode()).isEqualTo("entry-01");
    assertThat(response.name()).isEqualTo(device.name());
    assertThat(response.operatorUserId()).isEqualTo(user.id());
    assertThat(response.mqttProvisioningStatus()).isEqualTo(MqttProvisioningStatus.PROVISIONED);
    verify(devices).updateCatalogMetadata(admin, device.id(), changes);
  }

  @Test
  void validatesSuppliedFieldsAndRejectsExplicitNull() {
    var invalid = json.readValue("{\"deviceCode\":\"-invalid\"}", UpdateCatalogDeviceRequest.class);
    var nameOnly = json.readValue("{\"name\":\"Entry screen\"}", UpdateCatalogDeviceRequest.class);
    try (var factory = Validation.buildDefaultValidatorFactory()) {
      assertThat(factory.getValidator().validate(invalid))
          .extracting(violation -> violation.getPropertyPath().toString())
          .containsExactly("deviceCode");
      assertThat(factory.getValidator().validate(nameOnly)).isEmpty();
    }
    assertThat(nameOnly.toChanges()).isEqualTo(new CatalogMetadataChanges(null, "Entry screen"));
    assertThatThrownBy(
            () -> json.readValue("{\"deviceCode\":null}", UpdateCatalogDeviceRequest.class))
        .isInstanceOf(JacksonException.class);
    assertThatThrownBy(() -> json.readValue("{\"name\":null}", UpdateCatalogDeviceRequest.class))
        .isInstanceOf(JacksonException.class);
  }

  @Test
  void returnsTheIssuedTokenInANoStoreCreatedResponse() {
    UUID deviceId = UUID.randomUUID();
    when(devices.issueApiToken(admin, deviceId)).thenReturn("test-device-token");

    var response = controller.issueApiToken(admin, deviceId);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(response.getBody())
        .isEqualTo(new DeviceApiTokenResponse(deviceId, "test-device-token"));
    assertThat(response.getBody().toString()).doesNotContain("test-device-token");
    verify(devices).issueApiToken(admin, deviceId);
  }

  @ParameterizedTest
  @EnumSource(MqttProvisioningStatus.class)
  void includesTheMqttProvisioningStatusInAdminReadResponses(MqttProvisioningStatus status) {
    Device device = deviceWithProvisioningStatus(status);
    when(devices.list(eq(admin), any())).thenReturn(new PageImpl<>(List.of(device)));
    when(devices.get(admin, device.id())).thenReturn(device);

    var list = json.valueToTree(controller.list(admin, 0, 20));
    var detail = json.valueToTree(controller.get(admin, device.id()));

    assertThat(list.path("items").path(0).path("mqttProvisioningStatus").asString())
        .isEqualTo(status.name());
    assertThat(detail.path("mqttProvisioningStatus").asString()).isEqualTo(status.name());
  }

  @Test
  void includesOperatorNamesOnlyForResolvedAssignmentsInTheAdminList() {
    var assigned = deviceWithProvisioningStatus(MqttProvisioningStatus.PROVISIONED);
    var unassigned = deviceWithOperator(null, MqttProvisioningStatus.NOT_REQUESTED);
    var missingName = deviceWithOperator(UUID.randomUUID(), MqttProvisioningStatus.PENDING);
    var page = List.of(assigned, unassigned, missingName);
    when(devices.list(eq(admin), any())).thenReturn(new PageImpl<>(page));
    when(devices.operatorNames(admin, page)).thenReturn(Map.of(user.id(), "Nguyễn Minh An"));
    when(devices.get(admin, assigned.id())).thenReturn(assigned);

    var items = json.valueToTree(controller.list(admin, 0, 20)).path("items");

    assertThat(items.path(0).path("operatorDisplayName").asString()).isEqualTo("Nguyễn Minh An");
    assertThat(items.path(0).path("operatorUserId").asString()).isEqualTo(user.id().toString());
    assertThat(items.path(1).has("operatorDisplayName")).isFalse();
    assertThat(items.path(2).has("operatorDisplayName")).isFalse();
    assertThat(items.path(2).path("operatorUserId").asString())
        .isEqualTo(missingName.operatorUserId().toString());
    assertThat(json.valueToTree(controller.get(admin, assigned.id())).has("operatorDisplayName"))
        .isFalse();
  }

  @Test
  void omitsAdminFieldsInUserReadResponses() {
    Device device = deviceWithProvisioningStatus(MqttProvisioningStatus.FAILED);
    when(devices.list(eq(user), any())).thenReturn(new PageImpl<>(List.of(device)));
    when(devices.get(user, device.id())).thenReturn(device);

    var list = json.valueToTree(controller.list(user, 0, 20));
    var detail = json.valueToTree(controller.get(user, device.id()));

    assertThat(list.path("items").path(0).has("mqttProvisioningStatus")).isFalse();
    assertThat(list.path("items").path(0).has("operatorDisplayName")).isFalse();
    assertThat(detail.has("operatorDisplayName")).isFalse();
    assertThat(detail.has("mqttProvisioningStatus")).isFalse();
  }

  @Test
  void returnsTheAssignedOperatorAndMqttStatus() {
    Device device = deviceWithProvisioningStatus(MqttProvisioningStatus.PENDING);
    when(devices.assign(admin, device.id(), user.email())).thenReturn(device);

    var response =
        json.valueToTree(controller.assign(admin, device.id(), new AssignDevice(user.email())));

    assertThat(response.path("operatorUserId").asString()).isEqualTo(user.id().toString());
    assertThat(response.path("mqttProvisioningStatus").asString()).isEqualTo("PENDING");
    assertThat(response.has("approvalStatus")).isFalse();
  }

  @Test
  void reportsTheScheduleVersionIdWhenInspectingAScheduleCommand() {
    UUID deviceId = UUID.randomUUID();
    UUID commandId = UUID.randomUUID();
    UUID versionId = UUID.randomUUID();
    var now = Instant.parse("2026-12-14T04:00:00Z");
    when(playback.get(user, deviceId, commandId))
        .thenReturn(
            new Command(
                commandId,
                deviceId,
                new PublishSchedule(versionId, List.of()),
                CommandStatus.ACKNOWLEDGED,
                1,
                now.plusSeconds(120),
                now,
                now.plusSeconds(1),
                now,
                null,
                0));

    var jsonResponse = json.valueToTree(controller.command(user, deviceId, commandId));

    assertThat(jsonResponse.path("type").asString()).isEqualTo("PUBLISH_SCHEDULE");
    assertThat(jsonResponse.path("scheduleVersionId").asString()).isEqualTo(versionId.toString());
    assertThat(jsonResponse.path("status").asString()).isEqualTo("ACKNOWLEDGED");
    assertThat(jsonResponse.has("mediaId")).isFalse();
  }

  private Device deviceWithProvisioningStatus(MqttProvisioningStatus status) {
    return deviceWithOperator(user.id(), status);
  }

  private Device deviceWithOperator(UUID operatorId, MqttProvisioningStatus status) {
    Instant createdAt = Instant.parse("2026-12-15T00:00:00Z");
    return new Device(
        UUID.randomUUID(),
        "screen-01",
        "Lobby screen",
        operatorId,
        new MqttProvisioning(
            status, status == MqttProvisioningStatus.PROVISIONED ? createdAt : null),
        null,
        null,
        createdAt,
        0);
  }
}
