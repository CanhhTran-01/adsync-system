package com.adsync.identity.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.adsync.identity.application.CurrentUser;
import com.adsync.identity.application.IdentityService;
import com.adsync.identity.application.JwtTokens;
import com.adsync.identity.domain.UserAccount.Role;
import java.time.Instant;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authorization.AuthorityAuthorizationManager;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;

class JwtSecurityTest {
  private final JwtConfiguration configuration = new JwtConfiguration();
  private final SecretKey key = configuration.jwtSigningKey("");
  private final JwtEncoder encoder = configuration.jwtEncoder(key);
  private final JwtDecoder decoder = configuration.jwtDecoder(key);
  private final UUID userId = UUID.randomUUID();

  @Test
  void issuesSignedTokenForOneHour() {
    var accessToken = new JwtTokens(encoder).issue(userId);
    Jwt decoded = decoder.decode(accessToken.accessToken());

    assertThat(decoded.getSubject()).isEqualTo(userId.toString());
    assertThat(decoded.getExpiresAt()).isEqualTo(decoded.getIssuedAt().plusSeconds(3600));
    assertThat(accessToken.expiresIn()).isEqualTo(3600);
    assertThat(accessToken.tokenType()).isEqualTo("Bearer");
  }

  @Test
  void rejectsTokenSignedWithDifferentKey() {
    String token = new JwtTokens(encoder).issue(userId).accessToken();
    var otherDecoder = configuration.jwtDecoder(configuration.jwtSigningKey(""));

    assertThatThrownBy(() -> otherDecoder.decode(token)).isInstanceOf(JwtException.class);
  }

  @Test
  void rejectsExpiredToken() {
    String token = sign(JwtTokens.ISSUER, Instant.now().minusSeconds(1));

    assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
  }

  @Test
  void rejectsTokenFromDifferentIssuer() {
    String token = sign("different-app", Instant.now().plusSeconds(60));

    assertThatThrownBy(() -> decoder.decode(token)).isInstanceOf(JwtException.class);
  }

  @ParameterizedTest
  @EnumSource(Role.class)
  void derivesAdminAccessFromTheCurrentDatabaseRole(Role role) {
    IdentityService identity = mock(IdentityService.class);
    CurrentUser user = new CurrentUser(userId, "member@example.test", null, role);
    when(identity.requireActiveUser(userId)).thenReturn(user);
    Jwt jwt = decoder.decode(new JwtTokens(encoder).issue(userId).accessToken());

    var authentication = IdentitySecurityConfiguration.authenticateJwt(jwt, identity);

    assertThat(authentication.getPrincipal()).isEqualTo(user);
    assertThat(authentication.getAuthorities())
        .extracting(GrantedAuthority::getAuthority)
        .containsExactly("ROLE_" + role.name());
    var decision =
        AuthorityAuthorizationManager.hasRole("ADMIN")
            .authorize(() -> authentication, new Object());
    assertThat(decision.isGranted()).isEqualTo(role == Role.ADMIN);
  }

  @Test
  void rejectsInvalidAccountId() {
    IdentityService identity = mock(IdentityService.class);
    Jwt jwt = Jwt.withTokenValue("test-token").header("alg", "HS256").subject("not-a-uuid").build();

    assertThatThrownBy(() -> IdentitySecurityConfiguration.authenticateJwt(jwt, identity))
        .isInstanceOf(BadCredentialsException.class);
  }

  private String sign(String issuer, Instant expiration) {
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer(issuer)
            .subject(userId.toString())
            .expiresAt(expiration)
            .build();
    var header = JwsHeader.with(MacAlgorithm.HS256).build();
    return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
  }
}
