package com.adsync.device.application;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.content.application.MediaDownloads;
import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.Command;
import com.adsync.device.domain.Device.CommandStatus;
import com.adsync.device.domain.Device.Play;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DevicePlayback {
  private final Devices devices;
  private final DeviceService deviceService;
  private final DeviceTelemetry telemetry;
  private final DeviceCommands commands;
  private final MediaDownloads media;

  @Transactional
  public Command play(CurrentUser user, UUID deviceId, UUID mediaId) {
    if (user.role() != Role.USER) {
      throw new AppException(ErrorCode.FORBIDDEN);
    }
    // Giữ quyền điều khiển ổn định trong lúc kiểm tra và lưu lệnh.
    Device device =
        devices
            .findForUpdate(deviceId)
            .filter(candidate -> user.id().equals(candidate.operatorUserId()))
            .orElseThrow(() -> new AppException(ErrorCode.DEVICE_NOT_FOUND));
    Instant now = Instant.now();
    if (telemetry.status(device, now) == Device.Status.OFFLINE) {
      throw new AppException(ErrorCode.DEVICE_OFFLINE);
    }
    media.requireOwnedReady(mediaId, user.id());
    var command =
        new Command(
            UUID.randomUUID(),
            deviceId,
            new Play(mediaId),
            CommandStatus.PENDING,
            0,
            now.plusSeconds(120),
            null,
            null,
            now,
            null,
            device.assignmentVersion());
    commands.create(command);
    return command;
  }

  public Command get(CurrentUser user, UUID deviceId, UUID commandId) {
    Device device = deviceService.get(user, deviceId);
    return commands
        .find(deviceId, commandId)
        .filter(
            command ->
                user.role() == Role.ADMIN
                    || command.assignmentVersion() == device.assignmentVersion())
        .orElseThrow(() -> new AppException(ErrorCode.DEVICE_COMMAND_NOT_FOUND));
  }
}
