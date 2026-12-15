package com.adsync.device.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Base64;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

class DeviceApiTokensTest {
  private static final String FIXTURE =
      Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[32]);
  private final DeviceApiTokens tokens = new DeviceApiTokens();

  @Test
  void generatesDistinctUnpaddedUrlSafeTokens() {
    String first = tokens.generate();
    String second = tokens.generate();

    assertThat(first).matches("[A-Za-z0-9_-]{43}").isNotEqualTo(second);
    assertThat(Base64.getUrlDecoder().decode(first)).hasSize(32);
    assertThat(tokens.hash(first)).hasValueSatisfying(hash -> assertThat(hash).hasSize(32));
  }

  @Test
  void hashesTheOriginalTokenBytesConsistentlyAcrossInstances() {
    byte[] expected =
        HexFormat.of().parseHex("66687aadf862bd776c8fc18b8e9f8e20089714856ee233b3902a591d0d5f2925");

    assertThat(tokens.hash(FIXTURE))
        .hasValueSatisfying(hash -> assertThat(hash).isEqualTo(expected));
    assertThat(new DeviceApiTokens().hash(FIXTURE))
        .hasValueSatisfying(hash -> assertThat(hash).isEqualTo(expected));
  }

  @Test
  void rejectsMissingOrInvalidTokenText() {
    assertThat(tokens.hash(null)).isEmpty();
    assertThat(tokens.hash("")).isEmpty();
    assertThat(tokens.hash(FIXTURE + "=")).isEmpty();
    assertThat(tokens.hash(FIXTURE.substring(0, 42) + "+")).isEmpty();
  }

  @Test
  void rejectsAnAlternateEncodingOfTheSameBytes() {
    String alternate = FIXTURE.substring(0, 42) + "B";
    assertThat(Base64.getUrlDecoder().decode(alternate))
        .isEqualTo(Base64.getUrlDecoder().decode(FIXTURE));

    assertThat(tokens.hash(alternate)).isEmpty();
  }
}
