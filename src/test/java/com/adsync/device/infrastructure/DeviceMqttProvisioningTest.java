package com.adsync.device.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.device.domain.Device.MqttProvisioningStatus;
import com.adsync.device.infrastructure.DeviceMqttProvisioning.Outcome;
import com.adsync.device.infrastructure.MosquittoDynamicSecurityClient.CreateClientResult;
import com.adsync.device.infrastructure.MosquittoDynamicSecurityClient.ExistingClientVerification;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

class DeviceMqttProvisioningTest {
  private static final String PASSWORD = "device-password-test";
  private static final Instant NOW = Instant.parse("2026-12-15T00:00:00Z");
  private final UUID deviceId = UUID.randomUUID();
  private final JpaDevices devices = mock(JpaDevices.class);
  private final DeviceMqttPasswords passwords = mock(DeviceMqttPasswords.class);
  private final MosquittoDynamicSecurityClient broker = mock(MosquittoDynamicSecurityClient.class);
  private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
  private final DeviceMqttProvisioning provisioning =
      new DeviceMqttProvisioning(devices, passwords, broker, new TransactionTemplate(manager));

  @BeforeEach
  void initializeTransaction() {
    when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
  }

  @Test
  void recordsProvisionedOnlyAfterBrokerConfirms() throws Exception {
    givenDevice(MqttProvisioningStatus.PENDING);
    when(broker.createClient(deviceId, PASSWORD)).thenReturn(new CreateClientResult(null));
    when(devices.markMqttProvisioned(eq(deviceId), any(Instant.class))).thenReturn(1);

    assertThat(provisioning.provision(deviceId, NOW)).isEqualTo(Outcome.PROVISIONED);

    var order = inOrder(manager, passwords, devices, broker);
    order.verify(devices).claimMqttProvisioningAttempt(deviceId, NOW, NOW.plusSeconds(60), 3);
    order.verify(manager).commit(any());
    order.verify(passwords).getOrCreatePendingPassword(deviceId);
    order.verify(devices).lockById(deviceId);
    order.verify(broker).createClient(deviceId, PASSWORD);
    order.verify(devices).markMqttProvisioned(eq(deviceId), any(Instant.class));
  }

  @Test
  void skipsWhenNoPasswordCanBePrepared() {
    givenAvailableAttempt();
    when(passwords.getOrCreatePendingPassword(deviceId)).thenReturn(Optional.empty());

    assertThat(provisioning.provision(deviceId, NOW)).isEqualTo(Outcome.SKIPPED);
    verify(devices, never()).lockById(deviceId);
    verifyNoInteractions(broker);
  }

  @Test
  void skipsBeforePreparingPasswordWhenTheAttemptCannotBeClaimed() {
    assertThat(provisioning.provision(deviceId, NOW)).isEqualTo(Outcome.SKIPPED);

    verify(devices).markMqttProvisioningExhausted(deviceId, NOW, 3);
    verifyNoInteractions(passwords, broker);
  }

  @Test
  void marksADueDeviceThatHasExhaustedItsAttemptsWithoutCallingBroker() {
    when(devices.markMqttProvisioningExhausted(deviceId, NOW, 3)).thenReturn(1);

    assertThat(provisioning.provision(deviceId, NOW)).isEqualTo(Outcome.FAILED);

    verifyNoInteractions(passwords, broker);
  }

  @Test
  void skipsWhenTheDeviceWasProvisionedWhileWaitingForItsLock() {
    givenDevice(MqttProvisioningStatus.PROVISIONED);

    assertThat(provisioning.provision(deviceId, NOW)).isEqualTo(Outcome.SKIPPED);
    verifyNoInteractions(broker);
  }

  @Test
  void retriesATimeoutAndAcceptsTheExistingAccountUsingTheSavedPassword() throws Exception {
    givenDevice(MqttProvisioningStatus.PENDING);
    when(broker.createClient(deviceId, PASSWORD))
        .thenThrow(new TimeoutException())
        .thenReturn(new CreateClientResult("Client already exists"));
    when(broker.verifyExistingClient(deviceId, PASSWORD))
        .thenReturn(ExistingClientVerification.MATCH);
    when(devices.markMqttProvisioned(eq(deviceId), any(Instant.class))).thenReturn(1);

    assertThat(provisioning.provision(deviceId, NOW)).isEqualTo(Outcome.RETRY);
    verify(devices, never()).markMqttProvisioned(eq(deviceId), any(Instant.class));
    verify(devices, never()).markMqttProvisioningFailed(eq(deviceId), any(Instant.class));
    assertThat(provisioning.provision(deviceId, NOW.plusSeconds(60)))
        .isEqualTo(Outcome.PROVISIONED);
    verify(broker).verifyExistingClient(deviceId, PASSWORD);
  }

  @Test
  void marksFailureWhenTheExistingAccountDoesNotMatch() throws Exception {
    givenDevice(MqttProvisioningStatus.PENDING);
    when(broker.createClient(deviceId, PASSWORD))
        .thenReturn(new CreateClientResult("Client already exists"));
    when(broker.verifyExistingClient(deviceId, PASSWORD))
        .thenReturn(ExistingClientVerification.MISMATCH);
    when(devices.markMqttProvisioningFailed(eq(deviceId), any(Instant.class))).thenReturn(1);

    assertThat(provisioning.provision(deviceId, NOW)).isEqualTo(Outcome.FAILED);
    verify(devices, never()).markMqttProvisioned(eq(deviceId), any(Instant.class));
  }

  @Test
  void leavesTheDevicePendingWhenBrokerVerificationIsInconclusive() throws Exception {
    givenDevice(MqttProvisioningStatus.PENDING);
    when(broker.createClient(deviceId, PASSWORD))
        .thenReturn(new CreateClientResult("Client already exists"));
    when(broker.verifyExistingClient(deviceId, PASSWORD))
        .thenReturn(ExistingClientVerification.RETRY);

    assertThat(provisioning.provision(deviceId, NOW)).isEqualTo(Outcome.RETRY);
    verify(devices, never()).markMqttProvisioned(eq(deviceId), any(Instant.class));
    verify(devices, never()).markMqttProvisioningFailed(eq(deviceId), any(Instant.class));
  }

  @Test
  void marksFailureAfterAConfirmedBrokerRejection() throws Exception {
    givenDevice(MqttProvisioningStatus.PENDING);
    when(broker.createClient(deviceId, PASSWORD))
        .thenReturn(new CreateClientResult("Existing MQTT device role has unexpected ACLs"));
    when(devices.markMqttProvisioningFailed(eq(deviceId), any(Instant.class))).thenReturn(1);

    assertThat(provisioning.provision(deviceId, NOW)).isEqualTo(Outcome.FAILED);
    verify(broker, never()).verifyExistingClient(eq(deviceId), eq(PASSWORD));
  }

  private void givenDevice(MqttProvisioningStatus status) {
    givenAvailableAttempt();
    var device = new DeviceEntity();
    ReflectionTestUtils.setField(device, "mqttProvisioningStatus", status);
    when(passwords.getOrCreatePendingPassword(deviceId)).thenReturn(Optional.of(PASSWORD));
    when(devices.lockById(deviceId)).thenReturn(Optional.of(device));
  }

  private void givenAvailableAttempt() {
    when(devices.claimMqttProvisioningAttempt(
            eq(deviceId), any(Instant.class), any(Instant.class), eq(3)))
        .thenReturn(1);
  }
}
