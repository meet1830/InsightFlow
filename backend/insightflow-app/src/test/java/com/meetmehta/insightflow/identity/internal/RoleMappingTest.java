package com.meetmehta.insightflow.identity.internal;

import static org.assertj.core.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority;

class RoleMappingTest {
  @Test
  void mapsOnlyRecognizedRoles() {
    var token =
        OidcIdToken.withTokenValue("fixture")
            .subject("demo")
            .claim("app_roles", List.of("ADMIN", "ANALYST", "OTHER"))
            .build();
    assertThat(SecurityConfig.mapRoles(List.of(new OidcUserAuthority(token))))
        .extracting(a -> a.getAuthority())
        .containsExactlyInAnyOrder("OIDC_USER", "ROLE_ADMIN", "ROLE_ANALYST");
  }
}
