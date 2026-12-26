package com.meetmehta.insightflow.identity.internal;

import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
class SessionController {
  private final TeamAccess access;

  SessionController(TeamAccess access) {
    this.access = access;
  }

  record Session(
      UUID id,
      String email,
      String displayName,
      boolean administrator,
      boolean analyst,
      String csrfToken) {}

  @GetMapping("/api/v1/me")
  Session me(CsrfToken csrf, @AuthenticationPrincipal OidcUser user) {
    var member = access.current();
    String displayName = user.getFullName();
    if (displayName == null || displayName.isBlank()) {
      displayName =
          java.util.stream.Stream.of(user.getGivenName(), user.getFamilyName())
              .filter(part -> part != null && !part.isBlank())
              .collect(java.util.stream.Collectors.joining(" "));
    }
    return new Session(
        member.id,
        member.email,
        displayName.strip(),
        member.administrator,
        member.analyst,
        csrf.getToken());
  }
}
