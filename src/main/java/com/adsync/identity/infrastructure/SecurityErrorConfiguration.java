package com.adsync.identity.infrastructure;

import com.adsync.common.api.ApiError;
import com.adsync.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import tools.jackson.databind.ObjectMapper;

@Configuration(proxyBeanMethods = false)
class SecurityErrorConfiguration {
  @Bean
  AuthenticationEntryPoint authenticationEntryPoint(ObjectMapper json) {
    return (request, response, error) -> {
      response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
      writeError(json, request, response, ErrorCode.UNAUTHORIZED);
    };
  }

  @Bean
  AccessDeniedHandler accessDeniedHandler(ObjectMapper json) {
    return (request, response, error) -> writeError(json, request, response, ErrorCode.FORBIDDEN);
  }

  private static void writeError(
      ObjectMapper json,
      HttpServletRequest request,
      HttpServletResponse response,
      ErrorCode errorCode)
      throws IOException {
    response.setStatus(errorCode.getHttpStatus().value());
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    json.writeValue(response.getOutputStream(), ApiError.of(errorCode, request.getRequestURI()));
  }
}
