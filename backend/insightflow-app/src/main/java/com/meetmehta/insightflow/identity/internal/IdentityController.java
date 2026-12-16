package com.meetmehta.insightflow.identity.internal;

import java.util.*;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
class IdentityController {
  private final AdministrationService administration;

  IdentityController(AdministrationService administration) {
    this.administration = administration;
  }

  record Profile(String username, List<String> roles, String csrf) {}

  @GetMapping("/api/v1/me")
  Profile me(OAuth2AuthenticationToken auth, CsrfToken csrf) {
    var user = (OidcUser) auth.getPrincipal();
    return new Profile(
        user.getPreferredUsername(),
        auth.getAuthorities().stream()
            .map(a -> a.getAuthority())
            .filter(a -> a.startsWith("ROLE_"))
            .map(a -> a.substring(5))
            .toList(),
        csrf.getToken());
  }

  @GetMapping("/api/v1/admin/summary")
  Map<String, String> summary() {
    return administration.summary();
  }
}
