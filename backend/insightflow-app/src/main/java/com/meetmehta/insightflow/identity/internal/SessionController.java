package com.meetmehta.insightflow.identity.internal;

import java.util.UUID;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
class SessionController {
  private final TeamAccess access;

  SessionController(TeamAccess access) {
    this.access = access;
  }

  record Session(UUID id, String email, boolean administrator, boolean analyst, String csrfToken) {}

  @GetMapping("/api/v1/me")
  Session me(CsrfToken csrf) {
    var member = access.current();
    return new Session(
        member.id, member.email, member.administrator, member.analyst, csrf.getToken());
  }
}
