package com.adsync.device.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.adsync.device.api.DeviceController.DeviceApiTokenResponse;
import com.adsync.device.application.DevicePlayback;
import com.adsync.device.application.DeviceService;
import com.adsync.device.application.DeviceTelemetry;
import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.domain.UserAccount.Role;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class DeviceControllerTest {
  @Test
  void returnsTheIssuedTokenInANoStoreCreatedResponse() {
    var devices = mock(DeviceService.class);
    var controller =
        new DeviceController(devices, mock(DeviceTelemetry.class), mock(DevicePlayback.class));
    var admin = new CurrentUser(UUID.randomUUID(), "admin@example.test", "Admin", Role.ADMIN);
    UUID deviceId = UUID.randomUUID();
    when(devices.issueApiToken(admin, deviceId)).thenReturn("test-device-token");

    var response = controller.issueApiToken(admin, deviceId);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(response.getBody())
        .isEqualTo(new DeviceApiTokenResponse(deviceId, "test-device-token"));
    assertThat(response.getBody().toString()).doesNotContain("test-device-token");
    verify(devices).issueApiToken(admin, deviceId);
  }
}
