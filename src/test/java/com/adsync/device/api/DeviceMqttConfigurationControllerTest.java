package com.adsync.device.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.application.DeviceService;
import com.adsync.device.application.DeviceService.MqttConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class DeviceMqttConfigurationControllerTest {
  private final DeviceService devices = mock(DeviceService.class);
  private final DeviceMqttConfigurationController controller =
      new DeviceMqttConfigurationController(devices);
  private final MockHttpServletRequest request =
      new MockHttpServletRequest("GET", DeviceMqttConfigurationController.PATH);
  private final MockHttpServletResponse response = new MockHttpServletResponse();

  @Test
  void returnsTheDeviceConfigurationWithNoStore() {
    UUID id = UUID.randomUUID();
    var configuration = new MqttConfiguration(id, id.toString(), "mqtt-password-test");
    request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer test-device-token");
    when(devices.getMqttConfiguration("test-device-token")).thenReturn(configuration);

    var result = controller.getConfiguration(request, response);

    assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(result.getHeaders().getCacheControl()).isEqualTo("no-store");
    assertThat(result.getBody()).isEqualTo(configuration);
  }

  @Test
  void challengesAMalformedBearerHeaderBeforeCallingTheService() {
    request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer invalid token");

    assertThatThrownBy(() -> controller.getConfiguration(request, response))
        .isInstanceOfSatisfying(
            AppException.class,
            error ->
                assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_DEVICE_API_TOKEN));
    assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE))
        .isEqualTo("Bearer realm=\"device\"");
    verifyNoInteractions(devices);
  }
}
