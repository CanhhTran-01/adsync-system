package com.adsync.identity.infrastructure;

import com.adsync.identity.application.JwtTokens;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

@Configuration(proxyBeanMethods = false)
class JwtConfiguration {
  @Bean
  SecretKey jwtSigningKey(@Value("${adsync.identity.jwt-secret}") String configuredSecret) {
    // Nếu bỏ trống, tạo khóa riêng cho lần chạy hiện tại để dùng ở môi trường local.
    if (configuredSecret.isBlank()) {
      byte[] key = new byte[32];
      new SecureRandom().nextBytes(key);
      return new SecretKeySpec(key, "HmacSHA256");
    }

    byte[] key;
    try {
      key = Base64.getDecoder().decode(configuredSecret);
    } catch (IllegalArgumentException ignored) {
      throw new IllegalStateException("ADSYNC_JWT_SECRET must be valid Base64");
    }
    if (key.length < 32) {
      throw new IllegalStateException("ADSYNC_JWT_SECRET must decode to at least 32 bytes");
    }
    return new SecretKeySpec(key, "HmacSHA256");
  }

  @Bean
  JwtEncoder jwtEncoder(SecretKey jwtSigningKey) {
    return NimbusJwtEncoder.withSecretKey(jwtSigningKey).algorithm(MacAlgorithm.HS256).build();
  }

  @Bean
  JwtDecoder jwtDecoder(SecretKey jwtSigningKey) {
    NimbusJwtDecoder decoder =
        NimbusJwtDecoder.withSecretKey(jwtSigningKey).macAlgorithm(MacAlgorithm.HS256).build();
    JwtTimestampValidator timestamps = new JwtTimestampValidator(Duration.ZERO);
    timestamps.setAllowEmptyExpiryClaim(false);
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(new JwtIssuerValidator(JwtTokens.ISSUER), timestamps));
    return decoder;
  }
}
