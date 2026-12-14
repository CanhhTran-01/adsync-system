package com.adsync.device.api;

import com.adsync.device.application.DevicePlayback;
import com.adsync.device.application.DeviceService;
import com.adsync.device.application.DeviceTelemetry;
import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.Command;
import com.adsync.device.domain.Device.CommandStatus;
import com.adsync.identity.application.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/devices")
@RequiredArgsConstructor
class DeviceController {
  private final DeviceService devices;
  private final DeviceTelemetry telemetry;
  private final DevicePlayback playback;

  @PostMapping("/register")
  ResponseEntity<DeviceResponse> register(
      @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody RegisterDevice request) {
    Device device =
        devices.register(user, request.deviceCode(), request.name(), request.operatorUserId());
    return ResponseEntity.created(URI.create("/api/v1/devices/" + device.id()))
        .body(deviceResponse(device, Instant.now()));
  }

  @GetMapping
  DevicePage list(
      @AuthenticationPrincipal CurrentUser user,
      @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    var query = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
    var results = devices.list(user, query);
    Instant now = Instant.now();
    return new DevicePage(
        results.map(device -> deviceResponse(device, now)).getContent(),
        results.getNumber(),
        results.getSize(),
        results.getTotalElements(),
        results.getTotalPages());
  }

  @GetMapping("/{deviceId}")
  DeviceResponse get(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID deviceId) {
    return deviceResponse(devices.get(user, deviceId), Instant.now());
  }

  @PutMapping("/{deviceId}/operator")
  DeviceResponse assign(
      @AuthenticationPrincipal CurrentUser user,
      @PathVariable UUID deviceId,
      @Valid @RequestBody AssignOperator request) {
    return deviceResponse(devices.assign(user, deviceId, request.operatorUserId()), Instant.now());
  }

  @PostMapping("/{deviceId}/commands")
  ResponseEntity<CommandResponse> play(
      @AuthenticationPrincipal CurrentUser user,
      @PathVariable UUID deviceId,
      @Valid @RequestBody PlayRequest request) {
    Command command = playback.play(user, deviceId, request.mediaId());
    return ResponseEntity.accepted()
        .location(URI.create("/api/v1/devices/" + deviceId + "/commands/" + command.id()))
        .body(CommandResponse.from(command));
  }

  @GetMapping("/{deviceId}/commands/{commandId}")
  CommandResponse command(
      @AuthenticationPrincipal CurrentUser user,
      @PathVariable UUID deviceId,
      @PathVariable UUID commandId) {
    return CommandResponse.from(playback.get(user, deviceId, commandId));
  }

  private DeviceResponse deviceResponse(Device device, Instant now) {
    return new DeviceResponse(
        device.id(),
        device.code(),
        device.name(),
        device.operatorUserId(),
        telemetry.status(device, now),
        device.lastSeenAt(),
        device.softwareVersion(),
        device.createdAt());
  }

  record RegisterDevice(
      @NotBlank @Pattern(regexp = "[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}") String deviceCode,
      @NotBlank @Size(max = 255) String name,
      UUID operatorUserId) {}

  record AssignOperator(@NotNull UUID operatorUserId) {}

  enum CommandType {
    PLAY
  }

  record PlayRequest(@NotNull CommandType type, @NotNull UUID mediaId) {}

  record DeviceResponse(
      UUID deviceId,
      String deviceCode,
      String name,
      UUID operatorUserId,
      Device.Status status,
      Instant lastSeenAt,
      String softwareVersion,
      Instant createdAt) {}

  record DevicePage(
      List<DeviceResponse> items, int page, int size, long totalElements, int totalPages) {}

  record CommandResponse(
      UUID commandId,
      UUID deviceId,
      CommandType type,
      UUID mediaId,
      CommandStatus status,
      int attemptCount,
      Instant expiresAt,
      Instant sentAt,
      Instant acknowledgedAt,
      Instant createdAt,
      String lastError) {
    static CommandResponse from(Command command) {
      return new CommandResponse(
          command.id(),
          command.deviceId(),
          CommandType.PLAY,
          command.payload().mediaId(),
          command.status(),
          command.attemptCount(),
          command.expiresAt(),
          command.sentAt(),
          command.acknowledgedAt(),
          command.createdAt(),
          command.lastError());
    }
  }
}
