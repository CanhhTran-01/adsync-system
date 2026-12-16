package com.adsync.device.api;

import com.adsync.common.api.ApiError;
import com.adsync.common.error.AppException;
import com.adsync.common.error.ErrorCode;
import com.adsync.device.application.DeviceService;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.BearerTokenAuthenticationToken;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import tools.jackson.databind.ObjectMapper;

@Configuration(proxyBeanMethods = false)
class DevicePlaybackEventSecurity {
  @Bean
  @Order(1)
  SecurityFilterChain devicePlaybackEventFilterChain(
      HttpSecurity http, DeviceService devices, ObjectMapper json) throws Exception {
    AuthenticationEntryPoint unauthorized =
        (request, response, failure) -> {
          var error = ApiError.of(ErrorCode.INVALID_DEVICE_API_TOKEN, request.getRequestURI());
          response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer realm=\"device\"");
          response.setStatus(error.status());
          response.setContentType(MediaType.APPLICATION_JSON_VALUE);
          json.writeValue(response.getOutputStream(), error);
        };
    return http.securityMatcher(
            PathPatternRequestMatcher.withDefaults()
                .matcher(HttpMethod.POST, DevicePlaybackEventsController.PATH))
        .csrf(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .requestCache(AbstractHttpConfigurer::disable)
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(authorize -> authorize.anyRequest().authenticated())
        .exceptionHandling(errors -> errors.authenticationEntryPoint(unauthorized))
        .oauth2ResourceServer(
            oauth ->
                oauth
                    .authenticationEntryPoint(unauthorized)
                    .authenticationManagerResolver(
                        request ->
                            authentication ->
                                authenticate(
                                    devices, (BearerTokenAuthenticationToken) authentication)))
        .build();
  }

  private static UsernamePasswordAuthenticationToken authenticate(
      DeviceService devices, BearerTokenAuthenticationToken bearer) {
    try {
      var deviceId = devices.authenticateApiToken(bearer.getToken());
      return UsernamePasswordAuthenticationToken.authenticated(deviceId, null, List.of());
    } catch (AppException error) {
      if (error.getErrorCode() == ErrorCode.INVALID_DEVICE_API_TOKEN) {
        throw new BadCredentialsException("Invalid device API token");
      }
      throw error;
    }
  }
}
