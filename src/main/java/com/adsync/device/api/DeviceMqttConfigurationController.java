package com.adsync.device.api;

import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.application.DeviceService;
import com.adsync.device.application.DeviceService.MqttConfiguration;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class DeviceMqttConfigurationController {
  static final String PATH = "/api/v1/device/mqtt-config";
  private static final DefaultBearerTokenResolver BEARER_TOKENS = new DefaultBearerTokenResolver();
  private final DeviceService devices;

  @GetMapping(PATH)
  ResponseEntity<MqttConfiguration> getConfiguration(
      HttpServletRequest request, HttpServletResponse response) {
    try {
      var configuration = devices.getMqttConfiguration(resolveToken(request));
      return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(configuration);
    } catch (AppException error) {
      if (error.getErrorCode() == ErrorCode.INVALID_DEVICE_API_TOKEN) {
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer realm=\"device\"");
      }
      throw error;
    }
  }

  private static String resolveToken(HttpServletRequest request) {
    try {
      return BEARER_TOKENS.resolve(request);
    } catch (OAuth2AuthenticationException ignored) {
      throw new AppException(ErrorCode.INVALID_DEVICE_API_TOKEN);
    }
  }
}
