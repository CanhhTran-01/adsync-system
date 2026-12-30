package com.adsync.device.api;

import com.adsync.device.application.DevicePlayback;
import com.adsync.device.application.DeviceService;
import com.adsync.device.application.DeviceTelemetry;
import com.adsync.device.domain.Device;
import com.adsync.device.domain.Device.Command;
import com.adsync.device.domain.Device.CommandStatus;
import com.adsync.device.domain.Device.MqttProvisioningStatus;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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

  @PostMapping("/catalog")
  ResponseEntity<DeviceResponse> addCatalogDevice(
      @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody AddCatalogDevice request) {
    Device device = devices.addCatalogDevice(user, request.deviceCode(), request.name());
    return ResponseEntity.created(URI.create("/api/v1/devices/" + device.id()))
        .body(deviceResponse(device, Instant.now(), true));
  }

  @PatchMapping("/{deviceId}")
  DeviceResponse updateCatalogMetadata(
      @AuthenticationPrincipal CurrentUser user,
      @PathVariable UUID deviceId,
      @Valid @RequestBody UpdateCatalogDeviceRequest request) {
    Device device = devices.updateCatalogMetadata(user, deviceId, request.toChanges());
    return deviceResponse(device, Instant.now(), true);
  }

  @PostMapping("/{deviceId}/api-token")
  ResponseEntity<DeviceApiTokenResponse> issueApiToken(
      @AuthenticationPrincipal CurrentUser user, @PathVariable UUID deviceId) {
    String token = devices.issueApiToken(user, deviceId);
    return ResponseEntity.status(HttpStatus.CREATED)
        .cacheControl(CacheControl.noStore())
        .body(new DeviceApiTokenResponse(deviceId, token));
  }

  @PutMapping("/{deviceId}/assignment")
  DeviceResponse assign(
      @AuthenticationPrincipal CurrentUser user,
      @PathVariable UUID deviceId,
      @Valid @RequestBody AssignDevice request) {
    return deviceResponse(devices.assign(user, deviceId, request.email()), Instant.now(), true);
  }

  @DeleteMapping("/{deviceId}/assignment")
  ResponseEntity<Void> unassign(
      @AuthenticationPrincipal CurrentUser user,
      @PathVariable UUID deviceId,
      @RequestParam @Min(0) int assignmentVersion) {
    devices.unassign(user, deviceId, assignmentVersion);
    return ResponseEntity.noContent().build();
  }

  @GetMapping
  DevicePage<DeviceResponse> list(
      @AuthenticationPrincipal CurrentUser user,
      @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    var query = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
    var results = devices.list(user, query);
    Instant now = Instant.now();
    boolean isAdmin = user.role() == Role.ADMIN;
    var operatorNames = devices.operatorNames(user, results.getContent());
    return DevicePage.from(
        results.map(
            device -> {
              UUID operatorId = device.operatorUserId();
              String name = operatorId == null ? null : operatorNames.get(operatorId);
              return deviceResponse(device, now, isAdmin, name);
            }));
  }

  @GetMapping("/{deviceId}")
  DeviceResponse get(@AuthenticationPrincipal CurrentUser user, @PathVariable UUID deviceId) {
    return deviceResponse(devices.get(user, deviceId), Instant.now(), user.role() == Role.ADMIN);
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

  private DeviceResponse deviceResponse(Device device, Instant now, boolean isAdmin) {
    return deviceResponse(device, now, isAdmin, null);
  }

  private DeviceResponse deviceResponse(
      Device device, Instant now, boolean isAdmin, String operatorDisplayName) {
    return new DeviceResponse(
        device.id(),
        device.code(),
        device.name(),
        device.operatorUserId(),
        isAdmin ? operatorDisplayName : null,
        telemetry.status(device, now),
        device.lastSeenAt(),
        device.softwareVersion(),
        device.createdAt(),
        device.assignmentVersion(),
        isAdmin ? device.mqttProvisioning().status() : null);
  }

  record AddCatalogDevice(
      @NotBlank @Pattern(regexp = Device.CODE_PATTERN) String deviceCode,
      @NotBlank @Size(max = 255) String name) {}

  record DeviceApiTokenResponse(UUID deviceId, String token) {
    @Override
    public String toString() {
      return "DeviceApiTokenResponse[deviceId=" + deviceId + "]";
    }
  }

  record AssignDevice(@NotBlank @Email @Size(max = 254) String email) {}

  enum CommandType {
    PLAY
  }

  record PlayRequest(@NotNull CommandType type, @NotNull UUID mediaId) {}

  record DeviceResponse(
      UUID deviceId,
      String deviceCode,
      String name,
      UUID operatorUserId,
      @JsonInclude(JsonInclude.Include.NON_NULL) String operatorDisplayName,
      Device.Status status,
      Instant lastSeenAt,
      String softwareVersion,
      Instant createdAt,
      int assignmentVersion,
      @JsonInclude(JsonInclude.Include.NON_NULL) MqttProvisioningStatus mqttProvisioningStatus) {}

  record DevicePage<T>(List<T> items, int page, int size, long totalElements, int totalPages) {
    static <T> DevicePage<T> from(Page<T> results) {
      return new DevicePage<>(
          results.getContent(),
          results.getNumber(),
          results.getSize(),
          results.getTotalElements(),
          results.getTotalPages());
    }
  }

  record CommandResponse(
      UUID commandId,
      UUID deviceId,
      Device.CommandType type,
      @JsonInclude(JsonInclude.Include.NON_NULL) UUID mediaId,
      @JsonInclude(JsonInclude.Include.NON_NULL) UUID scheduleVersionId,
      CommandStatus status,
      int attemptCount,
      Instant expiresAt,
      Instant sentAt,
      Instant acknowledgedAt,
      Instant createdAt,
      String lastError) {
    static CommandResponse from(Command command) {
      var payload = command.payload();
      return new CommandResponse(
          command.id(),
          command.deviceId(),
          command.type(),
          payload instanceof Device.Play play ? play.mediaId() : null,
          payload instanceof Device.PublishSchedule schedule ? schedule.scheduleVersionId() : null,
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
