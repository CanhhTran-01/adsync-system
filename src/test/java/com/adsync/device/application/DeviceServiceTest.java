package com.adsync.device.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.application.DeviceService.MqttConfiguration;
import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.ApprovalStatus;
import com.adsync.device.domain.Device.MqttProvisioning;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

class DeviceServiceTest {
  private final Devices devices = mock(Devices.class);
  private final DeviceApiTokens apiTokens = new DeviceApiTokens();
  private final ProvisionedMqttPasswords mqttPasswords = mock(ProvisionedMqttPasswords.class);
  private final DeviceService service = new DeviceService(devices, apiTokens, mqttPasswords);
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
    assertThat(device.approvalStatus()).isEqualTo(ApprovalStatus.APPROVED);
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
  void adminReceivesTheInitialTokenAfterSavingItsHash() {
    UUID deviceId = UUID.randomUUID();
    when(devices.saveApiTokenHashIfMissing(eq(deviceId), any(byte[].class), any(Instant.class)))
        .thenReturn(true);

    String token = service.issueApiToken(admin, deviceId);

    var hash = ArgumentCaptor.forClass(byte[].class);
    verify(devices).saveApiTokenHashIfMissing(eq(deviceId), hash.capture(), any(Instant.class));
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
  void issuingASecondTokenReturnsConflict() {
    var device = deviceWithApproval(ApprovalStatus.APPROVED);
    when(devices.find(device.id())).thenReturn(Optional.of(device));

    assertThatThrownBy(() -> service.issueApiToken(admin, device.id()))
        .isInstanceOfSatisfying(
            AppException.class,
            error ->
                assertThat(error.getErrorCode())
                    .isEqualTo(ErrorCode.DEVICE_API_TOKEN_ALREADY_ISSUED));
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

  @ParameterizedTest
  @EnumSource(
      value = ApprovalStatus.class,
      names = {"PENDING", "APPROVED"})
  void returnsTheRegistrationForTheSameUser(ApprovalStatus approvalStatus) {
    var reserved = deviceWithApproval(approvalStatus);
    when(devices.find(reserved.id())).thenReturn(Optional.of(reserved));

    assertThat(service.register(user, reserved.id())).isEqualTo(reserved);
    verify(devices).reserveAvailable(eq(reserved.id()), eq(user.id()), any(Instant.class));
  }

  @Test
  void cannotRegisterADeviceReservedByAnotherUser() {
    var other = new CurrentUser(UUID.randomUUID(), "other@example.test", "Other", Role.USER);
    var reserved = deviceWithApproval(ApprovalStatus.PENDING);
    when(devices.find(reserved.id())).thenReturn(Optional.of(reserved));

    assertThatThrownBy(() -> service.register(other, reserved.id()))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_NOT_AVAILABLE));
  }

  @Test
  void cannotResubmitARejectedRegistration() {
    var rejected = deviceWithApproval(ApprovalStatus.REJECTED);
    when(devices.find(rejected.id())).thenReturn(Optional.of(rejected));

    assertThatThrownBy(() -> service.register(user, rejected.id()))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_NOT_AVAILABLE));
  }

  @Test
  void cannotRegisterAMissingDevice() {
    assertThatThrownBy(() -> service.register(user, UUID.randomUUID()))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_NOT_FOUND));
  }

  @Test
  void adminCannotSubmitRegistration() {
    assertThatThrownBy(() -> service.register(admin, UUID.randomUUID()))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(devices);
  }

  @Test
  void adminApprovesDeviceUsingOwnAccountAsReviewer() {
    var approved = deviceWithApproval(ApprovalStatus.APPROVED);
    var ids = List.of(approved.id());
    when(devices.findAllById(ids)).thenReturn(List.of(approved));

    assertThat(service.approve(admin, ids)).containsExactly(approved);

    verify(devices)
        .reviewPending(eq(ids), eq(ApprovalStatus.APPROVED), eq(admin.id()), any(Instant.class));
  }

  @Test
  void approvesDistinctDevicesAndReturnsThemInRequestOrder() {
    var first = deviceWithApproval(ApprovalStatus.APPROVED);
    var second = deviceWithApproval(ApprovalStatus.APPROVED);
    var ids = List.of(first.id(), second.id());
    when(devices.findAllById(ids)).thenReturn(List.of(second, first));

    assertThat(service.approve(admin, List.of(first.id(), second.id(), first.id())))
        .containsExactly(first, second);
    verify(devices)
        .reviewPending(eq(ids), eq(ApprovalStatus.APPROVED), eq(admin.id()), any(Instant.class));
  }

  @Test
  void userCannotApproveDevice() {
    assertThatThrownBy(() -> service.approve(user, List.of(UUID.randomUUID())))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(devices);
  }

  @Test
  void rejectedDeviceCannotBeApproved() {
    var approved = deviceWithApproval(ApprovalStatus.APPROVED);
    var rejected = deviceWithApproval(ApprovalStatus.REJECTED);
    var ids = List.of(approved.id(), rejected.id());
    when(devices.findAllById(ids)).thenReturn(List.of(approved, rejected));

    assertThatThrownBy(() -> service.approve(admin, ids))
        .isInstanceOfSatisfying(
            AppException.class,
            error ->
                assertThat(error.getErrorCode())
                    .isEqualTo(ErrorCode.DEVICE_REGISTRATION_NOT_PENDING));
  }

  @Test
  void failsTheBatchWhenADeviceDoesNotExist() {
    var approved = deviceWithApproval(ApprovalStatus.APPROVED);
    var ids = List.of(approved.id(), UUID.randomUUID());
    when(devices.findAllById(ids)).thenReturn(List.of(approved));

    assertThatThrownBy(() -> service.approve(admin, ids))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_NOT_FOUND));
  }

  @Test
  void adminRejectsDevicesUsingOwnAccountAsReviewer() {
    var first = deviceWithApproval(ApprovalStatus.REJECTED);
    var second = deviceWithApproval(ApprovalStatus.REJECTED);
    var ids = List.of(first.id(), second.id());
    when(devices.findAllById(ids)).thenReturn(List.of(second, first));

    assertThat(service.reject(admin, ids)).containsExactly(first, second);

    verify(devices)
        .reviewPending(eq(ids), eq(ApprovalStatus.REJECTED), eq(admin.id()), any(Instant.class));
  }

  @Test
  void userCannotRejectDevice() {
    assertThatThrownBy(() -> service.reject(user, List.of(UUID.randomUUID())))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(devices);
  }

  @Test
  void approvedDeviceCannotBeRejected() {
    var approved = deviceWithApproval(ApprovalStatus.APPROVED);
    var ids = List.of(approved.id());
    when(devices.findAllById(ids)).thenReturn(List.of(approved));

    assertThatThrownBy(() -> service.reject(admin, ids))
        .isInstanceOfSatisfying(
            AppException.class,
            error ->
                assertThat(error.getErrorCode())
                    .isEqualTo(ErrorCode.DEVICE_REGISTRATION_NOT_PENDING));
  }

  @Test
  void adminCanListPendingDevicesAcrossOperators() {
    var page = PageRequest.of(0, 20);
    var results = Page.<Device>empty(page);
    when(devices.list(ApprovalStatus.PENDING, page)).thenReturn(results);

    assertThat(service.list(admin, ApprovalStatus.PENDING, page)).isSameAs(results);
  }

  @ParameterizedTest
  @NullSource
  @EnumSource(ApprovalStatus.class)
  void userListsOnlyAssignedDevices(ApprovalStatus approvalStatus) {
    var page = PageRequest.of(0, 20);
    var results = Page.<Device>empty(page);
    when(devices.listForOperator(user.id(), approvalStatus, page)).thenReturn(results);

    assertThat(service.list(user, approvalStatus, page)).isSameAs(results);
    verify(devices).listForOperator(user.id(), approvalStatus, page);
    verifyNoMoreInteractions(devices);
  }

  @Test
  void userCanListAvailableDevices() {
    var page = PageRequest.of(0, 20);
    var results = Page.<Device>empty(page);
    when(devices.listAvailable(page)).thenReturn(results);

    assertThat(service.listAvailable(user, page)).isSameAs(results);
  }

  @Test
  void adminCannotUseTheAgencyDeviceCatalog() {
    assertThatThrownBy(() -> service.listAvailable(admin, PageRequest.of(0, 20)))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN));
    verifyNoInteractions(devices);
  }

  @Test
  void acceptsApprovedDevicesAssignedToTheUser() {
    var first = deviceWithApproval(ApprovalStatus.APPROVED);
    var second = deviceWithApproval(ApprovalStatus.APPROVED);
    var ids = List.of(first.id(), second.id());
    when(devices.findAllById(ids)).thenReturn(List.of(second, first));

    service.requireApprovedAssignments(user, ids);

    verify(devices).findAllById(ids);
  }

  @Test
  void skipsTheDeviceLookupWhenThereAreNoTargets() {
    service.requireApprovedAssignments(user, List.of());

    verifyNoInteractions(devices);
  }

  @ParameterizedTest
  @EnumSource(
      value = ApprovalStatus.class,
      names = {"PENDING", "REJECTED"})
  void rejectsAssignmentsThatAreNotApproved(ApprovalStatus approvalStatus) {
    var device = deviceWithApproval(approvalStatus);
    var ids = List.of(device.id());
    when(devices.findAllById(ids)).thenReturn(List.of(device));

    assertThatThrownBy(() -> service.requireApprovedAssignments(user, ids))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_NOT_APPROVED));
  }

  @Test
  void hidesDevicesAssignedToAnotherUser() {
    var other = new CurrentUser(UUID.randomUUID(), "other@example.test", "Other", Role.USER);
    var device = deviceWithApproval(ApprovalStatus.APPROVED);
    var ids = List.of(device.id());
    when(devices.findAllById(ids)).thenReturn(List.of(device));

    assertThatThrownBy(() -> service.requireApprovedAssignments(other, ids))
        .isInstanceOfSatisfying(
            AppException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DEVICE_NOT_FOUND));
  }

  private Device deviceWithApproval(ApprovalStatus approvalStatus) {
    return new Device(
        UUID.randomUUID(),
        "screen-1",
        "Lobby screen",
        user.id(),
        approvalStatus,
        MqttProvisioning.notRequested(),
        null,
        null,
        Instant.now());
  }
}
