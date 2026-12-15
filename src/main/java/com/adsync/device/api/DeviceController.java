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
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
        .body(deviceResponse(device, Instant.now()));
  }

  @PostMapping("/{deviceId}/api-token")
  ResponseEntity<DeviceApiTokenResponse> issueApiToken(
      @AuthenticationPrincipal CurrentUser user, @PathVariable UUID deviceId) {
    String token = devices.issueApiToken(user, deviceId);
    return ResponseEntity.status(HttpStatus.CREATED)
        .cacheControl(CacheControl.noStore())
        .body(new DeviceApiTokenResponse(deviceId, token));
  }

  @PostMapping("/register")
  DeviceResponse register(
      @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody RegisterDevice request) {
    return deviceResponse(devices.register(user, request.deviceId()), Instant.now());
  }

  @PostMapping("/approve")
  List<DeviceResponse> approve(
      @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody ReviewRequest request) {
    return deviceResponses(devices.approve(user, request.deviceIds()));
  }

  @PostMapping("/reject")
  List<DeviceResponse> reject(
      @AuthenticationPrincipal CurrentUser user, @Valid @RequestBody ReviewRequest request) {
    return deviceResponses(devices.reject(user, request.deviceIds()));
  }

  @GetMapping
  DevicePage<DeviceResponse> list(
      @AuthenticationPrincipal CurrentUser user,
      @RequestParam(required = false) Device.ApprovalStatus approvalStatus,
      @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    var query = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
    var results = devices.list(user, approvalStatus, query);
    Instant now = Instant.now();
    boolean includeMqttProvisioning = user.role() == Role.ADMIN;
    return DevicePage.from(
        results.map(device -> deviceResponse(device, now, includeMqttProvisioning)));
  }

  @GetMapping("/available")
  DevicePage<AvailableDeviceResponse> listAvailable(
      @AuthenticationPrincipal CurrentUser user,
      @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
    var query = PageRequest.of(page, size, Sort.by("code"));
    var results = devices.listAvailable(user, query);
    return DevicePage.from(
        results.map(
            device -> new AvailableDeviceResponse(device.id(), device.code(), device.name())));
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

  private List<DeviceResponse> deviceResponses(List<Device> reviewed) {
    Instant now = Instant.now();
    return reviewed.stream().map(device -> deviceResponse(device, now)).toList();
  }

  private DeviceResponse deviceResponse(Device device, Instant now) {
    return deviceResponse(device, now, false);
  }

  private DeviceResponse deviceResponse(
      Device device, Instant now, boolean includeMqttProvisioning) {
    return new DeviceResponse(
        device.id(),
        device.code(),
        device.name(),
        device.operatorUserId(),
        device.approvalStatus(),
        telemetry.status(device, now),
        device.lastSeenAt(),
        device.softwareVersion(),
        device.createdAt(),
        includeMqttProvisioning ? device.mqttProvisioning().status() : null);
  }

  record AddCatalogDevice(
      @NotBlank @Pattern(regexp = "[a-zA-Z0-9][a-zA-Z0-9_-]{0,63}") String deviceCode,
      @NotBlank @Size(max = 255) String name) {}

  record DeviceApiTokenResponse(UUID deviceId, String token) {
    @Override
    public String toString() {
      return "DeviceApiTokenResponse[deviceId=" + deviceId + "]";
    }
  }

  record RegisterDevice(@NotNull UUID deviceId) {}

  record ReviewRequest(@NotEmpty List<@NotNull UUID> deviceIds) {}

  enum CommandType {
    PLAY
  }

  record PlayRequest(@NotNull CommandType type, @NotNull UUID mediaId) {}

  record DeviceResponse(
      UUID deviceId,
      String deviceCode,
      String name,
      UUID operatorUserId,
      Device.ApprovalStatus approvalStatus,
      Device.Status status,
      Instant lastSeenAt,
      String softwareVersion,
      Instant createdAt,
      @JsonInclude(JsonInclude.Include.NON_NULL) MqttProvisioningStatus mqttProvisioningStatus) {}

  record AvailableDeviceResponse(UUID deviceId, String deviceCode, String name) {}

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
