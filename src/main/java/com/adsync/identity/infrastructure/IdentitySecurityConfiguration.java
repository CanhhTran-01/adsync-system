package com.adsync.identity.infrastructure;

import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.application.IdentityService;
import jakarta.servlet.DispatcherType;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;

@Configuration(proxyBeanMethods = false)
class IdentitySecurityConfiguration {
  @Bean
  SecurityFilterChain identitySecurity(
      HttpSecurity http,
      IdentityService identity,
      AuthenticationEntryPoint authenticationEntryPoint,
      AccessDeniedHandler accessDeniedHandler)
      throws Exception {
    // API dùng Bearer token qua header và không tạo phiên đăng nhập bằng cookie.
    return http.csrf(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            authorize ->
                authorize
                    .dispatcherTypeMatchers(DispatcherType.ERROR)
                    .permitAll()
                    .requestMatchers(
                        HttpMethod.GET,
                        "/",
                        "/index.html",
                        "/assets/**",
                        "/simulator/**",
                        "/simulator_1/index.html",
                        "/simulator_2/index.html")
                    .permitAll()
                    .requestMatchers(
                        HttpMethod.HEAD,
                        "/",
                        "/index.html",
                        "/assets/**",
                        "/simulator/**",
                        "/simulator_1/index.html",
                        "/simulator_2/index.html")
                    .permitAll()
                    .requestMatchers(HttpMethod.POST, "/api/v1/auth/login")
                    .permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/v1/users/me")
                    .authenticated()
                    .requestMatchers("/api/v1/users", "/api/v1/users/**")
                    .hasRole("ADMIN")
                    .requestMatchers(HttpMethod.POST, "/api/v1/media")
                    .hasRole("USER")
                    .requestMatchers(HttpMethod.GET, "/api/v1/media", "/api/v1/media/{mediaId}")
                    .hasAnyRole("ADMIN", "USER")
                    .requestMatchers(
                        HttpMethod.GET, "/api/v1/playlists", "/api/v1/playlists/{playlistId}")
                    .hasRole("USER")
                    .requestMatchers(
                        HttpMethod.POST,
                        "/api/v1/playlists",
                        "/api/v1/playlists/{playlistId}/items")
                    .hasRole("USER")
                    .requestMatchers(
                        HttpMethod.PATCH,
                        "/api/v1/playlists/{playlistId}",
                        "/api/v1/playlists/{playlistId}/items/reorder")
                    .hasRole("USER")
                    .requestMatchers(
                        HttpMethod.DELETE,
                        "/api/v1/playlists/{playlistId}",
                        "/api/v1/playlists/{playlistId}/items/{itemId}")
                    .hasRole("USER")
                    .requestMatchers(HttpMethod.POST, "/api/v1/campaigns")
                    .hasRole("USER")
                    .requestMatchers(
                        HttpMethod.GET, "/api/v1/campaigns", "/api/v1/campaigns/{campaignId}")
                    .hasRole("USER")
                    .requestMatchers(HttpMethod.PATCH, "/api/v1/campaigns/{campaignId}")
                    .hasRole("USER")
                    .requestMatchers(HttpMethod.DELETE, "/api/v1/campaigns/{campaignId}")
                    .hasRole("USER")
                    .requestMatchers(HttpMethod.PUT, "/api/v1/campaigns/{campaignId}/devices")
                    .hasRole("USER")
                    .requestMatchers(HttpMethod.POST, "/api/v1/ai/operations/summary")
                    .hasAnyRole("ADMIN", "USER")
                    .requestMatchers(
                        HttpMethod.GET,
                        "/api/v1/ai/operations/sessions",
                        "/api/v1/ai/operations/sessions/{id}")
                    .hasAnyRole("ADMIN", "USER")
                    .requestMatchers(HttpMethod.DELETE, "/api/v1/ai/operations/sessions/{id}")
                    .hasAnyRole("ADMIN", "USER")
                    .requestMatchers(
                        "/api/v1/ai/reconciliation/**", "/api/v1/ai/scheduling/sessions/**")
                    .hasRole("USER")
                    .requestMatchers(
                        HttpMethod.POST,
                        "/api/v1/ai/scheduling/preview",
                        "/api/v1/ai/scheduling/drafts/{draftId}/explanation",
                        "/api/v1/schedules/optimize",
                        "/api/v1/schedules/{scheduleVersionId}/approve",
                        "/api/v1/schedules/{scheduleVersionId}/publish")
                    .hasRole("USER")
                    .requestMatchers(
                        HttpMethod.GET,
                        "/api/v1/schedules",
                        "/api/v1/schedules/{scheduleVersionId}")
                    .hasRole("USER")
                    .requestMatchers(HttpMethod.PUT, "/api/v1/devices/{deviceId}/assignment")
                    .hasRole("ADMIN")
                    .requestMatchers(HttpMethod.PATCH, "/api/v1/devices/{deviceId}")
                    .hasRole("ADMIN")
                    .requestMatchers(HttpMethod.DELETE, "/api/v1/devices/{deviceId}/assignment")
                    .hasRole("ADMIN")
                    .requestMatchers(
                        HttpMethod.POST,
                        "/api/v1/devices/catalog",
                        "/api/v1/devices/{deviceId}/api-token")
                    .hasRole("ADMIN")
                    .requestMatchers(HttpMethod.POST, "/api/v1/devices/{deviceId}/commands")
                    .hasRole("USER")
                    .requestMatchers(HttpMethod.GET, "/api/v1/playback-logs")
                    .hasAnyRole("ADMIN", "USER")
                    .requestMatchers(
                        HttpMethod.GET,
                        "/api/v1/devices",
                        "/api/v1/devices/{deviceId}",
                        "/api/v1/devices/{deviceId}/commands/{commandId}")
                    .authenticated()
                    .anyRequest()
                    .denyAll())
        .exceptionHandling(
            errors ->
                errors
                    .authenticationEntryPoint(authenticationEntryPoint)
                    .accessDeniedHandler(accessDeniedHandler))
        .oauth2ResourceServer(
            oauth ->
                oauth
                    .authenticationEntryPoint(authenticationEntryPoint)
                    .jwt(
                        jwt ->
                            jwt.jwtAuthenticationConverter(
                                token -> authenticateJwt(token, identity))))
        .build();
  }

  static AbstractAuthenticationToken authenticateJwt(Jwt jwt, IdentityService identity) {
    // Sau khi chữ ký và hạn dùng hợp lệ, lấy quyền mới nhất của tài khoản từ cơ sở dữ liệu.
    String subject = jwt.getSubject();
    if (subject == null) {
      throw new BadCredentialsException("Invalid token subject");
    }
    UUID userId;
    try {
      userId = UUID.fromString(subject);
    } catch (IllegalArgumentException ignored) {
      throw new BadCredentialsException("Invalid token subject");
    }
    CurrentUser user = identity.requireActiveUser(userId);
    var authority = new SimpleGrantedAuthority("ROLE_" + user.role().name());
    return UsernamePasswordAuthenticationToken.authenticated(user, null, List.of(authority));
  }
}
