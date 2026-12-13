package com.adsync.identity.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.adsync.common.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import tools.jackson.databind.json.JsonMapper;

class SecurityErrorConfigurationTest {
  private final JsonMapper json = new JsonMapper();
  private final SecurityErrorConfiguration config = new SecurityErrorConfiguration();

  @Test
  void authenticationEntryPointReturnsJsonAndBearerChallenge() throws Exception {
    var request = new MockHttpServletRequest("GET", "/api/v1/users/me");
    var response = new MockHttpServletResponse();

    config
        .authenticationEntryPoint(json)
        .commence(request, response, new BadCredentialsException("Invalid token"));

    assertErrorResponse(response, ErrorCode.UNAUTHORIZED, request.getRequestURI());
    assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE)).isEqualTo("Bearer");
  }

  @Test
  void accessDeniedHandlerReturnsForbiddenJson() throws Exception {
    var request = new MockHttpServletRequest("GET", "/api/v1/users");
    var response = new MockHttpServletResponse();

    config.accessDeniedHandler(json).handle(request, response, new AccessDeniedException("Denied"));

    assertErrorResponse(response, ErrorCode.FORBIDDEN, request.getRequestURI());
  }

  private void assertErrorResponse(
      MockHttpServletResponse response, ErrorCode errorCode, String path) {
    var body = json.readTree(response.getContentAsByteArray());
    assertThat(response.getStatus()).isEqualTo(errorCode.getHttpStatus().value());
    assertThat(response.getContentType()).isEqualTo(MediaType.APPLICATION_JSON_VALUE);
    assertThat(body.path("status").asInt()).isEqualTo(response.getStatus());
    assertThat(body.path("code").asString()).isEqualTo(errorCode.getCode());
    assertThat(body.path("message").asString()).isEqualTo(errorCode.getMessage());
    assertThat(body.path("path").asString()).isEqualTo(path);
  }
}
