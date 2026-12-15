package com.adsync.device.application;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.ApprovalStatus;
import com.adsync.device.domain.Device.MqttProvisioning;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DeviceService {
  private final Devices devices;
  private final DeviceApiTokens apiTokens;
  private final ProvisionedMqttPasswords mqttPasswords;

  @Transactional
  public Device addCatalogDevice(CurrentUser user, String code, String name) {
    requireAdmin(user);
    var device =
        new Device(
            UUID.randomUUID(),
            code.toLowerCase(Locale.ROOT),
            name.strip(),
            null,
            ApprovalStatus.APPROVED,
            MqttProvisioning.notRequested(),
            null,
            null,
            Instant.now());
    if (!devices.addCatalogDevice(device)) {
      throw new AppException(ErrorCode.DEVICE_CODE_EXISTS);
    }
    return device;
  }

  @Transactional
  public String issueApiToken(CurrentUser user, UUID deviceId) {
    requireAdmin(user);
    String token = apiTokens.generate();
    byte[] tokenHash =
        apiTokens
            .hash(token)
            .orElseThrow(() -> new IllegalStateException("Generated device API token is invalid"));

    // Chỉ trả token gốc khi bản băm của lần cấp này được ghi thành công.
    if (devices.saveApiTokenHashIfMissing(deviceId, tokenHash, Instant.now())) {
      return token;
    }
    if (devices.find(deviceId).isEmpty()) {
      throw new AppException(ErrorCode.DEVICE_NOT_FOUND);
    }
    throw new AppException(ErrorCode.DEVICE_API_TOKEN_ALREADY_ISSUED);
  }

  public UUID authenticateApiToken(String token) {
    return apiTokens
        .hash(token)
        .flatMap(devices::findDeviceIdByApiTokenHash)
        .orElseThrow(() -> new AppException(ErrorCode.INVALID_DEVICE_API_TOKEN));
  }

  @Transactional(readOnly = true)
  public MqttConfiguration getMqttConfiguration(String token) {
    UUID deviceId = authenticateApiToken(token);
    String password =
        mqttPasswords
            .findProvisionedPassword(deviceId)
            .orElseThrow(() -> new AppException(ErrorCode.DEVICE_MQTT_CONFIGURATION_NOT_READY));
    return new MqttConfiguration(deviceId, deviceId.toString(), password);
  }

  @Transactional
  public Device register(CurrentUser user, UUID deviceId) {
    requireUser(user);
    devices.reserveAvailable(deviceId, user.id(), Instant.now());

    // Đọc kết quả giữ chỗ để xử lý cả yêu cầu gửi lại và yêu cầu trùng giữa các đại lý.
    Device device =
        devices.find(deviceId).orElseThrow(() -> new AppException(ErrorCode.DEVICE_NOT_FOUND));
    if (!user.id().equals(device.operatorUserId())
        || device.approvalStatus() == ApprovalStatus.REJECTED) {
      throw new AppException(ErrorCode.DEVICE_NOT_AVAILABLE);
    }
    return device;
  }

  @Transactional
  public List<Device> approve(CurrentUser user, List<UUID> deviceIds) {
    return review(user, deviceIds, ApprovalStatus.APPROVED);
  }

  @Transactional
  public List<Device> reject(CurrentUser user, List<UUID> deviceIds) {
    return review(user, deviceIds, ApprovalStatus.REJECTED);
  }

  private List<Device> review(CurrentUser user, List<UUID> deviceIds, ApprovalStatus decision) {
    requireAdmin(user);
    List<UUID> ids = deviceIds.stream().distinct().toList();
    devices.reviewPending(ids, decision, user.id(), Instant.now());

    // Kiểm tra toàn bộ kết quả trong cùng giao dịch để hoàn tác nếu có yêu cầu không hợp lệ.
    var devicesById =
        devices.findAllById(ids).stream()
            .collect(Collectors.toMap(Device::id, Function.identity()));
    if (devicesById.size() != ids.size()) {
      throw new AppException(ErrorCode.DEVICE_NOT_FOUND);
    }
    if (devicesById.values().stream().anyMatch(device -> device.approvalStatus() != decision)) {
      throw new AppException(ErrorCode.DEVICE_REGISTRATION_NOT_PENDING);
    }
    return ids.stream().map(devicesById::get).toList();
  }

  public Page<Device> list(CurrentUser user, ApprovalStatus approvalStatus, Pageable page) {
    return user.role() == Role.ADMIN
        ? devices.list(approvalStatus, page)
        : devices.listForOperator(user.id(), approvalStatus, page);
  }

  public Page<Device> listAvailable(CurrentUser user, Pageable page) {
    requireUser(user);
    return devices.listAvailable(page);
  }

  public Device get(CurrentUser user, UUID id) {
    Device device =
        devices.find(id).orElseThrow(() -> new AppException(ErrorCode.DEVICE_NOT_FOUND));
    if (user.role() != Role.ADMIN && !user.id().equals(device.operatorUserId())) {
      throw new AppException(ErrorCode.DEVICE_NOT_FOUND);
    }
    return device;
  }

  @Transactional(readOnly = true)
  public void requireApprovedAssignments(CurrentUser user, List<UUID> deviceIds) {
    requireUser(user);
    if (deviceIds.isEmpty()) {
      return;
    }

    var devicesById =
        devices.findAllById(deviceIds).stream()
            .collect(Collectors.toMap(Device::id, Function.identity()));
    for (UUID id : deviceIds) {
      Device device = devicesById.get(id);
      if (device == null || !user.id().equals(device.operatorUserId())) {
        throw new AppException(ErrorCode.DEVICE_NOT_FOUND);
      }
      if (device.approvalStatus() != ApprovalStatus.APPROVED) {
        throw new AppException(ErrorCode.DEVICE_NOT_APPROVED);
      }
    }
  }

  private static void requireAdmin(CurrentUser user) {
    if (user.role() != Role.ADMIN) {
      throw new AppException(ErrorCode.FORBIDDEN);
    }
  }

  private static void requireUser(CurrentUser user) {
    if (user.role() != Role.USER) {
      throw new AppException(ErrorCode.FORBIDDEN);
    }
  }

  public record MqttConfiguration(UUID deviceId, String username, String password) {
    @Override
    public String toString() {
      return "MqttConfiguration[deviceId=" + deviceId + "]";
    }
  }
}
