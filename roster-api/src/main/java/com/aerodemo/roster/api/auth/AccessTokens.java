package com.aerodemo.roster.api.auth;

import com.aerodemo.roster.api.common.RosterProperties;
import com.aerodemo.roster.persistence.user.UserAccount;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

/** Issues HS256 access tokens with the claims of PRD 14. */
@Component
public class AccessTokens {

  public static final String CLAIM_ROLE = "role";
  public static final String CLAIM_CREW_MEMBER_ID = "crewMemberId";

  private final JwtEncoder encoder;
  private final Clock clock;
  private final RosterProperties properties;

  public AccessTokens(JwtEncoder encoder, Clock clock, RosterProperties properties) {
    this.encoder = encoder;
    this.clock = clock;
    this.properties = properties;
  }

  public String issue(UserAccount user) {
    Instant now = clock.instant();
    JwtClaimsSet.Builder claims =
        JwtClaimsSet.builder()
            .subject(user.getId().toString())
            .issuedAt(now)
            .expiresAt(now.plus(properties.security().jwt().accessTokenTtl()))
            .id(UUID.randomUUID().toString())
            .claim(CLAIM_ROLE, user.getRole().name());
    if (user.getCrewMemberId() != null) {
      claims.claim(CLAIM_CREW_MEMBER_ID, user.getCrewMemberId().toString());
    }
    JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
    return encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
  }

  public long ttlSeconds() {
    return properties.security().jwt().accessTokenTtl().toSeconds();
  }
}
