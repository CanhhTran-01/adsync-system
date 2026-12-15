package com.adsync.device.infrastructure;

import com.adsync.device.domain.Device.MqttProvisioningStatus;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Component
@RequiredArgsConstructor
class DeviceMqttProvisioning {
  private static final int MAX_ATTEMPTS = 3;
  private static final long RETRY_DELAY_SECONDS = 60;

  private final JpaDevices devices;
  private final DeviceMqttPasswords passwords;
  private final MosquittoDynamicSecurityClient broker;
  private final TransactionTemplate transactions;

  // Hoàn tất giao dịch nhận lượt thử trước khi chuẩn bị mật khẩu và gọi broker.
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  public Outcome provision(UUID deviceId, Instant now) {
    var claimed =
        transactions.execute(
            status ->
                devices.claimMqttProvisioningAttempt(
                    deviceId, now, now.plusSeconds(RETRY_DELAY_SECONDS), MAX_ATTEMPTS));
    if (claimed == null || claimed != 1) {
      return transactions.execute(
          status ->
              devices.markMqttProvisioningExhausted(deviceId, now, MAX_ATTEMPTS) == 1
                  ? Outcome.FAILED
                  : Outcome.SKIPPED);
    }
    return passwords
        .getOrCreatePendingPassword(deviceId)
        .map(password -> transactions.execute(status -> provisionPending(deviceId, password)))
        .orElse(Outcome.SKIPPED);
  }

  private Outcome provisionPending(UUID deviceId, String password) {
    // Kiểm tra lại dưới khóa để chỉ một lượt cấp xử lý cùng thiết bị.
    boolean pending =
        devices
            .lockById(deviceId)
            .map(DeviceEntity::toDomain)
            .filter(device -> device.mqttProvisioning().status() == MqttProvisioningStatus.PENDING)
            .isPresent();
    if (!pending) {
      return Outcome.SKIPPED;
    }

    try {
      var created = broker.createClient(deviceId, password);
      if (created.succeeded()) {
        return recordProvisioned(deviceId);
      }
      if (created.alreadyExists()) {
        return reconcileExistingClient(deviceId, password);
      }
      return created.retryable() ? Outcome.RETRY : recordFailure(deviceId);
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      return Outcome.RETRY;
    } catch (MqttException | TimeoutException error) {
      return Outcome.RETRY;
    }
  }

  private Outcome reconcileExistingClient(UUID deviceId, String password)
      throws MqttException, InterruptedException, TimeoutException {
    // Thử đăng nhập khi thiết bị còn PENDING và đang được giữ khóa.
    return switch (broker.verifyExistingClient(deviceId, password)) {
      case MATCH -> recordProvisioned(deviceId);
      case MISMATCH -> recordFailure(deviceId);
      case RETRY -> Outcome.RETRY;
    };
  }

  private Outcome recordProvisioned(UUID deviceId) {
    return devices.markMqttProvisioned(deviceId, Instant.now()) == 1
        ? Outcome.PROVISIONED
        : Outcome.SKIPPED;
  }

  private Outcome recordFailure(UUID deviceId) {
    return devices.markMqttProvisioningFailed(deviceId, Instant.now()) == 1
        ? Outcome.FAILED
        : Outcome.SKIPPED;
  }

  enum Outcome {
    PROVISIONED,
    FAILED,
    RETRY,
    SKIPPED
  }
}
