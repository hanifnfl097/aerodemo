package com.aerodemo.roster.api.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Base64;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RefreshTokenCodecTest {

  @Test
  void generates256BitBase64UrlTokens() {
    String token = RefreshTokenCodec.generate();

    assertThat(token).matches("[A-Za-z0-9_-]{43}");
    assertThat(Base64.getUrlDecoder().decode(token)).hasSize(32);
  }

  @Test
  void tokensAreUnique() {
    Set<String> tokens = new HashSet<>();
    for (int i = 0; i < 1_000; i++) {
      tokens.add(RefreshTokenCodec.generate());
    }
    assertThat(tokens).hasSize(1_000);
  }

  @Test
  void hashIsLowerCaseSha256Hex() {
    // SHA-256("abc") from FIPS 180-2, appendix B.1
    assertThat(RefreshTokenCodec.hash("abc"))
        .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
  }
}
