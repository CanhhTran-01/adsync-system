package com.adsync.identity.api;

import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.application.IdentityService;
import com.adsync.identity.application.JwtTokens;
import com.adsync.identity.application.JwtTokens.AccessToken;
import com.adsync.identity.domain.UserAccount.Role;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
class IdentityController {
  private final IdentityService identity;
  private final JwtTokens jwtTokens;

  @PostMapping("/auth/login")
  ResponseEntity<AccessToken> login(@Valid @RequestBody LoginRequest request) {
    // Cấp JWT sau khi email, mật khẩu và trạng thái tài khoản đã được kiểm tra.
    CurrentUser user = identity.authenticate(request.email(), request.password());
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(jwtTokens.issue(user.id()));
  }

  @GetMapping("/users/me")
  UserProfile currentUser(@AuthenticationPrincipal CurrentUser user) {
    return new UserProfile(user.id(), user.email(), user.displayName(), user.role());
  }

  record LoginRequest(
      @NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 72) String password) {}

  record UserProfile(UUID id, String email, String displayName, Role role) {}
}
