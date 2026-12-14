package com.adsync.device.application;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.domain.Device;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.application.UserProvisioning;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DeviceService {
  private final Devices devices;
  private final UserProvisioning users;

  public Device register(CurrentUser user, String code, String name, UUID operatorId) {
    requireAdmin(user);
    if (operatorId != null) {
      users.requireActiveOperator(operatorId);
    }
    var device =
        new Device(
            UUID.randomUUID(),
            code.toLowerCase(Locale.ROOT),
            name.strip(),
            operatorId,
            null,
            null,
            Instant.now());
    if (!devices.register(device)) {
      throw new AppException(ErrorCode.DEVICE_CODE_EXISTS);
    }
    return device;
  }

  public Page<Device> list(CurrentUser user, Pageable page) {
    return user.role() == Role.ADMIN
        ? devices.list(page)
        : devices.listForOperator(user.id(), page);
  }

  public Device get(CurrentUser user, UUID id) {
    Device device =
        devices.find(id).orElseThrow(() -> new AppException(ErrorCode.DEVICE_NOT_FOUND));
    if (user.role() != Role.ADMIN && !user.id().equals(device.operatorUserId())) {
      throw new AppException(ErrorCode.DEVICE_NOT_FOUND);
    }
    return device;
  }

  @Transactional
  public Device assign(CurrentUser user, UUID id, UUID operatorId) {
    requireAdmin(user);
    devices.findForUpdate(id).orElseThrow(() -> new AppException(ErrorCode.DEVICE_NOT_FOUND));
    users.requireActiveOperator(operatorId);
    devices.assignOperator(id, operatorId, Instant.now());
    return get(user, id);
  }

  private static void requireAdmin(CurrentUser user) {
    if (user.role() != Role.ADMIN) {
      throw new AppException(ErrorCode.FORBIDDEN);
    }
  }
}
