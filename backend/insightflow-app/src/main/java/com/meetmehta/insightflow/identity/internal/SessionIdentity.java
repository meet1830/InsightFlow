package com.meetmehta.insightflow.identity.internal;

import com.meetmehta.insightflow.identity.api.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Component;

@Component
class SessionIdentity implements CurrentUser {
  public UserKey key() {
    var user = (OidcUser) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    return new UserKey(user.getIssuer().toString(), user.getSubject());
  }
}
