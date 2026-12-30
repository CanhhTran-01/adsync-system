package com.adsync.device.application;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.CatalogMetadataChanges;
import com.adsync.device.domain.Device.MqttProvisioning;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.application.IdentityService;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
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
  private final IdentityService identity;
  private final DeviceCommands commands;
  private final ApplicationEventPublisher events;

  @Transactional
  public Device addCatalogDevice(CurrentUser user, String code, String name) {
    requireAdmin(user);
    var device =
        new Device(
            UUID.randomUUID(),
            code.toLowerCase(Locale.ROOT),
            name.strip(),
            null,
            MqttProvisioning.notRequested(),
            null,
            null,
            Instant.now(),
            0);
    if (!devices.addCatalogDevice(device)) {
      throw new AppException(ErrorCode.DEVICE_CODE_EXISTS);
    }
    return device;
  }

  @Transactional
  public Device updateCatalogMetadata(
      CurrentUser admin, UUID deviceId, CatalogMetadataChanges changes) {
    requireAdmin(admin);
    if ((changes.deviceCode() != null && !changes.deviceCode().matches(Device.CODE_PATTERN))
        || (changes.name() != null
            && (changes.name().isBlank() || changes.name().length() > 255))) {
      throw new AppException(ErrorCode.VALIDATION_ERROR);
    }

    // Khóa thiết bị trước khi áp dụng các trường được gửi để hai lượt sửa riêng không ghi đè nhau.
    Device current =
        devices
            .findForUpdate(deviceId)
            .orElseThrow(() -> new AppException(ErrorCode.DEVICE_NOT_FOUND));
    String code =
        changes.deviceCode() == null
            ? current.code()
            : changes.deviceCode().toLowerCase(Locale.ROOT);
    String name = changes.name() == null ? current.name() : changes.name().strip();
    if (current.code().equals(code) && current.name().equals(name)) {
      return current;
    }
    devices.updateCatalogMetadata(deviceId, code, name, Instant.now());
    return current.withCatalogMetadata(code, name);
  }

  @Transactional
  public String issueApiToken(CurrentUser user, UUID deviceId) {
    requireAdmin(user);
    String token = apiTokens.generate();
    byte[] tokenHash =
        apiTokens
            .hash(token)
            .orElseThrow(() -> new IllegalStateException("Generated device API token is invalid"));

    // Thay bản băm trong một lần cập nhật để token cũ mất hiệu lực khi giao dịch hoàn tất.
    if (!devices.saveApiTokenHash(deviceId, tokenHash, Instant.now())) {
      throw new AppException(ErrorCode.DEVICE_NOT_FOUND);
    }
    return token;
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
  public Device assign(CurrentUser admin, UUID deviceId, String email) {
    requireAdmin(admin);
    UUID operatorId =
        identity
            .findActiveUserIdByEmail(email)
            .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
    devices.assignIfUnassigned(deviceId, operatorId, Instant.now());

    // Đọc kết quả để lượt gửi lại giữ nguyên người được gán và trạng thái cấp MQTT.
    Device device =
        devices.find(deviceId).orElseThrow(() -> new AppException(ErrorCode.DEVICE_NOT_FOUND));
    if (!operatorId.equals(device.operatorUserId())) {
      throw new AppException(ErrorCode.DEVICE_ALREADY_ASSIGNED);
    }
    return device;
  }

  @Transactional
  public void unassign(CurrentUser admin, UUID deviceId, int assignmentVersion) {
    requireAdmin(admin);
    Device device =
        devices
            .findForUpdate(deviceId)
            .orElseThrow(() -> new AppException(ErrorCode.DEVICE_NOT_FOUND));
    if (device.operatorUserId() == null) {
      return;
    }
    if (device.assignmentVersion() != assignmentVersion) {
      throw new AppException(ErrorCode.DEVICE_ASSIGNMENT_CHANGED);
    }

    // Khóa thiết bị đến khi hủy lệnh và gỡ mục tiêu chiến dịch trong cùng giao dịch.
    Instant now = Instant.now();
    commands.cancelActive(deviceId, now);
    devices.releaseAssignment(deviceId, now);
    events.publishEvent(new AssignmentReleased(deviceId));
  }

  @Transactional(readOnly = true)
  public Assignment deviceAssignment(String token) {
    return devices
        .find(authenticateApiToken(token))
        .map(device -> new Assignment(device.assignmentVersion(), device.operatorUserId() != null))
        .orElseThrow(() -> new AppException(ErrorCode.INVALID_DEVICE_API_TOKEN));
  }

  public Page<Device> list(CurrentUser user, Pageable page) {
    return user.role() == Role.ADMIN
        ? devices.list(page)
        : devices.listForOperator(user.id(), page);
  }

  public Map<UUID, String> operatorNames(CurrentUser user, List<Device> page) {
    if (user.role() != Role.ADMIN) {
      return Map.of();
    }
    // Chỉ tra cứu một lần cho các tài khoản được gán trên trang hiện tại.
    var ids =
        page.stream().map(Device::operatorUserId).filter(Objects::nonNull).distinct().toList();
    return ids.isEmpty() ? Map.of() : identity.findDisplayNames(ids);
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
  public void requireAssignments(CurrentUser user, List<UUID> deviceIds) {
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
    }
  }

  @Transactional
  public Device requireAssignmentForUpdate(CurrentUser user, UUID deviceId) {
    requireUser(user);
    return devices
        .findForUpdate(deviceId)
        .filter(device -> user.id().equals(device.operatorUserId()))
        .orElseThrow(() -> new AppException(ErrorCode.DEVICE_NOT_FOUND));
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

  public record Assignment(int assignmentVersion, boolean assigned) {}

  public record AssignmentReleased(UUID deviceId) {}

  public record MqttConfiguration(UUID deviceId, String username, String password) {
    @Override
    public String toString() {
      return "MqttConfiguration[deviceId=" + deviceId + "]";
    }
  }
}
