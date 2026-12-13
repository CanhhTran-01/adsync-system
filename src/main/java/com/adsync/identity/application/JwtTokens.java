package com.adsync.identity.application;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class JwtTokens {
  public static final String ISSUER = "adsync-system";

  private static final Duration TOKEN_LIFETIME = Duration.ofHours(1);
  private final JwtEncoder encoder;

  public AccessToken issue(UUID userId) {
    // Ghi ID tài khoản và hạn dùng vào JWT. Quyền được đọc từ tài khoản trên mỗi request.
    Instant issuedAt = Instant.now();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer(ISSUER)
            .subject(userId.toString())
            .issuedAt(issuedAt)
            .expiresAt(issuedAt.plus(TOKEN_LIFETIME))
            .build();
    JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
    String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    return new AccessToken(token, "Bearer", TOKEN_LIFETIME.toSeconds());
  }

  public record AccessToken(String accessToken, String tokenType, long expiresIn) {}
}
