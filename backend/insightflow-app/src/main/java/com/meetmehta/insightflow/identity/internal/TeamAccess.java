package com.meetmehta.insightflow.identity.internal;

import com.meetmehta.insightflow.identity.api.Access;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class TeamAccess implements Access {
  private final Memberships memberships;
  private final String administrator;

  TeamAccess(Memberships memberships, @Value("${identity.administrator}") String administrator) {
    this.memberships = memberships;
    this.administrator = administrator;
  }

  @EventListener(ApplicationReadyEvent.class)
  @Transactional
  public void bootstrap() {
    if (!administrator.isBlank()) memberships.bootstrap(normalize(administrator));
  }

  private static String normalize(String email) {
    return email.strip().toLowerCase(Locale.ROOT);
  }

  @Transactional
  public void admit(OidcUser user) {
    if (!Boolean.TRUE.equals(user.getEmailVerified()) || user.getEmail() == null) throw rejected();
    var member =
        memberships
            .findByEmailAndActiveTrue(normalize(user.getEmail()))
            .orElseThrow(TeamAccess::rejected);
    String issuer = user.getIssuer().toString();
    if (member.subject == null) {
      member.issuer = issuer;
      member.subject = user.getSubject();
    } else if (!member.subject.equals(user.getSubject()) || !member.issuer.equals(issuer)) {
      throw rejected();
    }
  }

  private static OAuth2AuthenticationException rejected() {
    return new OAuth2AuthenticationException(new OAuth2Error("access_denied"));
  }

  Membership current() {
    var authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication == null || !(authentication.getPrincipal() instanceof OidcUser user))
      throw new AccessDeniedException("Sign in required");
    return memberships
        .findByIssuerAndSubjectAndActiveTrue(user.getIssuer().toString(), user.getSubject())
        .filter(member -> member.email.equals(normalize(user.getEmail())))
        .orElseThrow(Revoked::new);
  }

  static final class Revoked extends AccessDeniedException {
    Revoked() {
      super("Access expired");
    }
  }

  public UUID requireAdministrator() {
    var member = current();
    if (!member.administrator) throw new AccessDeniedException("Administrator required");
    return member.id;
  }

  public UUID requireAnalyst() {
    var member = current();
    if (!member.analyst) throw new AccessDeniedException("Analyst required");
    return member.id;
  }
}
