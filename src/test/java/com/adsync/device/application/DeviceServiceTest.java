package com.adsync.device.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.application.DeviceService.AssignmentReleased;
import com.adsync.device.application.DeviceService.MqttConfiguration;
import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.CatalogMetadataChanges;
import com.adsync.device.domain.Device.MqttProvisioning;
import com.adsync.device.domain.Device.MqttProvisioningStatus;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.application.IdentityService;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

class DeviceServiceTest {
  private final Devices devices = mock(Devices.class);
  private final DeviceApiTokens apiTokens = new DeviceApiTokens();
  private final ProvisionedMqttPasswords mqttPasswords = mock(ProvisionedMqttPasswords.class);
  private final IdentityService identity = mock(IdentityService.class);
  private final DeviceCommands commands = mock(DeviceCommands.class);
  private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
  private final DeviceService service =
      new DeviceService(devices, apiTokens, mqttPasswords, identity, commands, events);
  private final CurrentUser admin =
      new CurrentUser(UUID.randomUUID(), "admin@example.test", "Admin", Role.ADMIN);
  private final CurrentUser user =
      new CurrentUser(UUID.randomUUID(), "agency@example.test", "Agency", Role.USER);

  @Test
  void adminAddsAnUnassignedDeviceToTheCatalog() {
    when(devices.addCatalogDevice(any(Device.class))).thenReturn(true);

    var device = service.addCatalogDevice(admin, "SCREEN-1", " Lobby screen ");

    assertThat(device.code()).isEqualTo("screen-1");
    assertThat(device.name()).isEqualTo("Lobby screen");
    assertThat(device.operatorUserId()).isNull();
    assertThat(device.mqttProvisioning()).isEqualTo(MqttProvisioning.notRequested());
    verify(devices).addCatalogDevice(device);
  }

  @Test
  void userCannotAddACatalogDevice() {
    assertThatThrownBy(() -> service.addCatalogDevice(user, "screen-1", "Lobby screen"))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(devices);
  }

  @Test
  void duplicateCatalogCodeReturnsConflict() {
    when(devices.addCatalogDevice(any(Device.class))).thenReturn(false);

    assertThatThrownBy(() -> service.addCatalogDevice(admin, "screen-1", "Lobby screen"))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_CODE_EXISTS));
  }

  @Test
  void adminUpdatesOnlySuppliedMetadataOnAnAssignedDevice() {
    var current = deviceAssignedTo(user.id(), MqttProvisioningStatus.PROVISIONED);
    when(devices.findForUpdate(current.id())).thenReturn(Optional.of(current));

    Device renamed =
        service.updateCatalogMetadata(
            admin, current.id(), new CatalogMetadataChanges(null, " Entry screen "));

    assertThat(renamed.name()).isEqualTo("Entry screen");
    assertThat(renamed).usingRecursiveComparison().ignoringFields("name").isEqualTo(current);
    verify(devices)
        .updateCatalogMetadata(
            eq(current.id()), eq(current.code()), eq("Entry screen"), any(Instant.class));

    when(devices.findForUpdate(current.id())).thenReturn(Optional.of(renamed));
    Device recoded =
        service.updateCatalogMetadata(
            admin, current.id(), new CatalogMetadataChanges("ENTRY-01", null));

    assertThat(recoded.code()).isEqualTo("entry-01");
    assertThat(recoded).usingRecursiveComparison().ignoringFields("code").isEqualTo(renamed);
    verify(devices)
        .updateCatalogMetadata(
            eq(current.id()), eq("entry-01"), eq(renamed.name()), any(Instant.class));
  }

  @Test
  void preservesTheCurrentRecordWhenNormalizedValuesMatch() {
    var current =
        deviceAssignedTo(user.id(), MqttProvisioningStatus.PROVISIONED)
            .withCatalogMetadata("entry-01", "Entry screen");
    when(devices.findForUpdate(current.id())).thenReturn(Optional.of(current));

    assertThat(
            service.updateCatalogMetadata(
                admin, current.id(), new CatalogMetadataChanges("ENTRY-01", " Entry screen ")))
        .isSameAs(current);

    verify(devices).findForUpdate(current.id());
    verifyNoMoreInteractions(devices);
  }

  @Test
  void rejectsNonAdminEditsAndInvalidMetadata() {
    UUID deviceId = UUID.randomUUID();
    assertThatThrownBy(
            () ->
                service.updateCatalogMetadata(
                    user, deviceId, new CatalogMetadataChanges(null, "Lobby")))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    assertThatThrownBy(
            () ->
                service.updateCatalogMetadata(
                    admin, deviceId, new CatalogMetadataChanges(null, " ")))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    assertThatThrownBy(
            () ->
                service.updateCatalogMetadata(
                    admin, deviceId, new CatalogMetadataChanges("entry 01", null)))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    verifyNoInteractions(devices);
  }

  @Test
  void editingAMissingDeviceReturnsNotFound() {
    UUID deviceId = UUID.randomUUID();
    assertThatThrownBy(
            () ->
                service.updateCatalogMetadata(
                    admin, deviceId, new CatalogMetadataChanges("entry-01", null)))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_NOT_FOUND));
  }

  @Test
  void adminReceivesTheInitialTokenAfterSavingItsHash() {
    UUID deviceId = UUID.randomUUID();
    when(devices.saveApiTokenHash(eq(deviceId), any(byte[].class), any(Instant.class)))
        .thenReturn(true);

    String token = service.issueApiToken(admin, deviceId);

    var hash = ArgumentCaptor.forClass(byte[].class);
    verify(devices).saveApiTokenHash(eq(deviceId), hash.capture(), any(Instant.class));
    assertThat(apiTokens.hash(token))
        .hasValueSatisfying(value -> assertThat(value).isEqualTo(hash.getValue()));
    verifyNoMoreInteractions(devices);
  }

  @Test
  void userCannotIssueADeviceToken() {
    assertThatThrownBy(() -> service.issueApiToken(user, UUID.randomUUID()))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(devices);
  }

  @Test
  void issuingATokenForAMissingDeviceReturnsNotFound() {
    assertThatThrownBy(() -> service.issueApiToken(admin, UUID.randomUUID()))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_NOT_FOUND));
  }

  @Test
  void issuingASecondTokenReplacesTheTokenUsedForAuthentication() {
    UUID deviceId = UUID.randomUUID();
    var storedHash = new AtomicReference<byte[]>();
    when(devices.saveApiTokenHash(eq(deviceId), any(byte[].class), any(Instant.class)))
        .thenAnswer(
            invocation -> {
              storedHash.set(invocation.getArgument(1, byte[].class));
              return true;
            });
    when(devices.findDeviceIdByApiTokenHash(any(byte[].class)))
        .thenAnswer(
            invocation ->
                Arrays.equals(storedHash.get(), invocation.getArgument(0, byte[].class))
                    ? Optional.of(deviceId)
                    : Optional.empty());

    String firstToken = service.issueApiToken(admin, deviceId);
    assertThat(service.authenticateApiToken(firstToken)).isEqualTo(deviceId);

    String secondToken = service.issueApiToken(admin, deviceId);

    assertThat(secondToken).isNotEqualTo(firstToken);
    assertThat(service.authenticateApiToken(secondToken)).isEqualTo(deviceId);
    assertThatThrownBy(() -> service.authenticateApiToken(firstToken))
        .isInstanceOfSatisfying(
            AppException.class,
            error ->
                assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_DEVICE_API_TOKEN));
  }

  @Test
  void authenticatesTheDeviceUsingItsTokenDigest() {
    UUID deviceId = UUID.randomUUID();
    String token = apiTokens.generate();
    byte[] expectedHash = apiTokens.hash(token).orElseThrow();
    when(devices.findDeviceIdByApiTokenHash(eq(expectedHash))).thenReturn(Optional.of(deviceId));

    assertThat(service.authenticateApiToken(token)).isEqualTo(deviceId);
    verify(devices).findDeviceIdByApiTokenHash(eq(expectedHash));
  }

  @Test
  void rejectsAMalformedDeviceTokenBeforeLookingUpItsDigest() {
    assertThatThrownBy(() -> service.authenticateApiToken("invalid-token"))
        .isInstanceOfSatisfying(
            AppException.class,
            error ->
                assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_DEVICE_API_TOKEN));
    verifyNoInteractions(devices);
  }

  @Test
  void rejectsAnUnrecognizedDeviceTokenWithTheSameError() {
    assertThatThrownBy(() -> service.authenticateApiToken(apiTokens.generate()))
        .isInstanceOfSatisfying(
            AppException.class,
            error ->
                assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_DEVICE_API_TOKEN));
    verify(devices).findDeviceIdByApiTokenHash(any(byte[].class));
  }

  @Test
  void returnsMqttCredentialsForTheAuthenticatedDevice() {
    UUID deviceId = UUID.randomUUID();
    String token = apiTokens.generate();
    when(devices.findDeviceIdByApiTokenHash(eq(apiTokens.hash(token).orElseThrow())))
        .thenReturn(Optional.of(deviceId));
    when(mqttPasswords.findProvisionedPassword(deviceId))
        .thenReturn(Optional.of("mqtt-password-test"));

    var configuration = service.getMqttConfiguration(token);

    assertThat(configuration)
        .isEqualTo(new MqttConfiguration(deviceId, deviceId.toString(), "mqtt-password-test"));
    assertThat(configuration.toString()).doesNotContain("mqtt-password-test");
    verify(mqttPasswords).findProvisionedPassword(deviceId);
  }

  @Test
  void rejectsConfigurationRequestsBeforeReadingPasswordsForInvalidTokens() {
    assertThatThrownBy(() -> service.getMqttConfiguration("invalid-token"))
        .isInstanceOfSatisfying(
            AppException.class,
            error ->
                assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_DEVICE_API_TOKEN));
    verifyNoInteractions(devices, mqttPasswords);
  }

  @Test
  void reportsThatMqttConfigurationIsNotReadyWhenNoPasswordIsAvailable() {
    UUID deviceId = UUID.randomUUID();
    String token = apiTokens.generate();
    when(devices.findDeviceIdByApiTokenHash(eq(apiTokens.hash(token).orElseThrow())))
        .thenReturn(Optional.of(deviceId));
    when(mqttPasswords.findProvisionedPassword(deviceId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.getMqttConfiguration(token))
        .isInstanceOfSatisfying(
            AppException.class,
            error ->
                assertThat(error.getErrorCode())
                    .isEqualTo(ErrorCode.DEVICE_MQTT_CONFIGURATION_NOT_READY));
  }

  @Test
  void adminAssignsTheDeviceAndReturnsThePendingMqttStatus() {
    var device = deviceAssignedTo(user.id(), MqttProvisioningStatus.PENDING);
    when(identity.findActiveUserIdByEmail(user.email())).thenReturn(Optional.of(user.id()));
    when(devices.find(device.id())).thenReturn(Optional.of(device));

    assertThat(service.assign(admin, device.id(), user.email())).isEqualTo(device);
    verify(devices).assignIfUnassigned(eq(device.id()), eq(user.id()), any(Instant.class));
  }

  @ParameterizedTest
  @EnumSource(MqttProvisioningStatus.class)
  void repeatingAnAssignmentReturnsItsExistingProvisioningState(MqttProvisioningStatus status) {
    var device = deviceAssignedTo(user.id(), status);
    when(identity.findActiveUserIdByEmail(user.email())).thenReturn(Optional.of(user.id()));
    when(devices.find(device.id())).thenReturn(Optional.of(device));

    assertThat(service.assign(admin, device.id(), user.email()).mqttProvisioning())
        .isEqualTo(device.mqttProvisioning());
  }

  @Test
  void userCannotAssignADevice() {
    assertThatThrownBy(() -> service.assign(user, UUID.randomUUID(), user.email()))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(identity, devices);
  }

  @Test
  void missingEligibleAccountPreventsAssignment() {
    when(identity.findActiveUserIdByEmail(user.email())).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.assign(admin, UUID.randomUUID(), user.email()))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.USER_NOT_FOUND));
    verifyNoInteractions(devices);
  }

  @Test
  void returnsNotFoundIfTheDeviceDoesNotExist() {
    UUID deviceId = UUID.randomUUID();
    when(identity.findActiveUserIdByEmail(user.email())).thenReturn(Optional.of(user.id()));
    when(devices.find(deviceId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.assign(admin, deviceId, user.email()))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_NOT_FOUND));
  }

  @Test
  void returnsConflictIfADeviceBelongsToAnotherUser() {
    var device = deviceAssignedTo(UUID.randomUUID(), MqttProvisioningStatus.PENDING);
    when(identity.findActiveUserIdByEmail(user.email())).thenReturn(Optional.of(user.id()));
    when(devices.find(device.id())).thenReturn(Optional.of(device));

    assertThatThrownBy(() -> service.assign(admin, device.id(), user.email()))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_ALREADY_ASSIGNED));
  }

  @Test
  void adminReleasesDeviceAndCancelsItsActiveCommands() {
    var device = deviceAssignedTo(user.id(), MqttProvisioningStatus.PROVISIONED);
    when(devices.findForUpdate(device.id())).thenReturn(Optional.of(device));

    service.unassign(admin, device.id(), device.assignmentVersion());

    var changes = inOrder(devices, commands, events);
    changes.verify(devices).findForUpdate(device.id());
    changes.verify(commands).cancelActive(eq(device.id()), any(Instant.class));
    changes.verify(devices).releaseAssignment(eq(device.id()), any(Instant.class));
    changes.verify(events).publishEvent(new AssignmentReleased(device.id()));
  }

  @Test
  void alreadyUnassignedDeviceDoesNotCancelCommandsOrAdvanceTheVersionAgain() {
    var device = deviceAssignedTo(null, MqttProvisioningStatus.PROVISIONED);
    when(devices.findForUpdate(device.id())).thenReturn(Optional.of(device));

    service.unassign(admin, device.id(), device.assignmentVersion());

    verify(devices).findForUpdate(device.id());
    verifyNoMoreInteractions(devices);
    verifyNoInteractions(commands, events);
  }

  @Test
  void rejectsAnUnassignmentConfirmedAgainstAnOlderAssignment() {
    var device = deviceAssignedTo(user.id(), MqttProvisioningStatus.PROVISIONED);
    when(devices.findForUpdate(device.id())).thenReturn(Optional.of(device));

    assertThatThrownBy(() -> service.unassign(admin, device.id(), device.assignmentVersion() - 1))
        .isInstanceOfSatisfying(
            AppException.class,
            error ->
                assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_ASSIGNMENT_CHANGED));
    verifyNoInteractions(commands, events);
  }

  @Test
  void userCannotReleaseADevice() {
    assertThatThrownBy(() -> service.unassign(user, UUID.randomUUID(), 0))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(devices, commands, events);
  }

  @Test
  void adminCanListTheEntireCatalog() {
    var page = PageRequest.of(0, 20);
    var results = Page.<Device>empty(page);
    when(devices.list(page)).thenReturn(results);

    assertThat(service.list(admin, page)).isSameAs(results);
  }

  @Test
  void looksUpDistinctOperatorsOnceForTheAdminPage() {
    UUID other = UUID.randomUUID();
    var page =
        List.of(
            deviceAssignedTo(user.id(), MqttProvisioningStatus.PENDING),
            deviceAssignedTo(null, MqttProvisioningStatus.NOT_REQUESTED),
            deviceAssignedTo(user.id(), MqttProvisioningStatus.PROVISIONED),
            deviceAssignedTo(other, MqttProvisioningStatus.PROVISIONED));
    var ids = List.of(user.id(), other);
    var names = Map.of(user.id(), "Nguyễn Minh An", other, "Trần Hà");
    when(identity.findDisplayNames(ids)).thenReturn(names);

    assertThat(service.operatorNames(admin, page)).isEqualTo(names);
    verify(identity).findDisplayNames(ids);
    verifyNoMoreInteractions(identity);
  }

  @Test
  void skipsOperatorLookupForUsersAndPagesWithoutAssignments() {
    var assigned = deviceAssignedTo(user.id(), MqttProvisioningStatus.PENDING);
    var unassigned = deviceAssignedTo(null, MqttProvisioningStatus.NOT_REQUESTED);

    assertThat(service.operatorNames(user, List.of(assigned))).isEmpty();
    assertThat(service.operatorNames(admin, List.of(unassigned))).isEmpty();
    assertThat(service.operatorNames(admin, List.of())).isEmpty();
    verifyNoInteractions(identity);
  }

  @Test
  void userListsOnlyAssignedDevices() {
    var page = PageRequest.of(0, 20);
    var results = Page.<Device>empty(page);
    when(devices.listForOperator(user.id(), page)).thenReturn(results);

    assertThat(service.list(user, page)).isSameAs(results);
    verify(devices).listForOperator(user.id(), page);
    verifyNoMoreInteractions(devices);
  }

  @Test
  void userCanReadTheAssignedDevice() {
    var device = deviceAssignedTo(user.id(), MqttProvisioningStatus.PENDING);
    when(devices.find(device.id())).thenReturn(Optional.of(device));

    assertThat(service.get(user, device.id())).isEqualTo(device);
  }

  @Test
  void userCannotReadAnotherUsersDevice() {
    var device = deviceAssignedTo(UUID.randomUUID(), MqttProvisioningStatus.PENDING);
    when(devices.find(device.id())).thenReturn(Optional.of(device));

    assertThatThrownBy(() -> service.get(user, device.id()))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_NOT_FOUND));
  }

  @Test
  void acceptsOfflineDevicesAssignedToTheCampaignOwner() {
    var first = deviceAssignedTo(user.id(), MqttProvisioningStatus.PENDING);
    var second = deviceAssignedTo(user.id(), MqttProvisioningStatus.NOT_REQUESTED);
    var ids = List.of(first.id(), second.id());
    when(devices.findAllById(ids)).thenReturn(List.of(second, first));

    service.requireAssignments(user, ids);

    verify(devices).findAllById(ids);
  }

  @Test
  void skipsTheDeviceLookupWhenThereAreNoTargets() {
    service.requireAssignments(user, List.of());

    verifyNoInteractions(devices);
  }

  @Test
  void rejectsDevicesAssignedToAnotherUserOrUnassigned() {
    var other = deviceAssignedTo(UUID.randomUUID(), MqttProvisioningStatus.PENDING);
    var unassigned = deviceAssignedTo(null, MqttProvisioningStatus.NOT_REQUESTED);

    for (var device : List.of(other, unassigned)) {
      var ids = List.of(device.id());
      when(devices.findAllById(ids)).thenReturn(List.of(device));

      assertThatThrownBy(() -> service.requireAssignments(user, ids))
          .isInstanceOfSatisfying(
              AppException.class,
              error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_NOT_FOUND));
    }
  }

  private Device deviceAssignedTo(UUID operatorId, MqttProvisioningStatus status) {
    Instant now = Instant.now();
    return new Device(
        UUID.randomUUID(),
        "screen-1",
        "Lobby screen",
        operatorId,
        new MqttProvisioning(status, status == MqttProvisioningStatus.PROVISIONED ? now : null),
        null,
        null,
        now,
        2);
  }
}
