package com.meetmehta.insightflow.identity.internal;

import com.meetmehta.insightflow.identity.api.Access;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.core.oidc.user.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class TeamAccess implements Access {
  private final Memberships memberships;
  private final String issuer;

  TeamAccess(
      Memberships memberships,
      @Value("${identity.issuer}") String issuer,
      @Value("${identity.administrator}") String administrator,
      @Value("${identity.administrator-subject}") String subject) {
    this.memberships = memberships;
    this.issuer = issuer;
    if (administrator.isBlank()
        || subject.isBlank()
        || memberships.bootstrap(normalize(administrator), issuer, subject) != 1) {
      throw new IllegalStateException("Check the configured bootstrap administrator identity");
    }
  }

  private static String normalize(String email) {
    return email.strip().toLowerCase(Locale.ROOT);
  }

  // Redis retains the admission ID. Roles are always checked against PostgreSQL.
  private static final class MemberPrincipal extends DefaultOidcUser {
    private static final long serialVersionUID = 1L;
    private final UUID membershipId;

    MemberPrincipal(OidcUser user, UUID membershipId) {
      super(user.getAuthorities(), user.getIdToken());
      this.membershipId = membershipId;
    }
  }

  @Transactional
  public OidcUser admit(OidcUser user) {
    if (user.getEmail() == null
        || user.getEmail().isBlank()
        || user.getSubject() == null
        || user.getSubject().isBlank()
        || user.getIssuer() == null
        || !issuer.equals(user.getIssuer().toString())) throw rejected();
    String email = normalize(user.getEmail());
    String subject = user.getSubject();
    memberships.enroll(email, issuer, subject);
    var member =
        memberships
            .findByIssuerAndSubjectAndActiveTrue(issuer, subject)
            .filter(m -> m.email.equals(email))
            .orElseThrow(TeamAccess::rejected);
    return new MemberPrincipal(user, member.id);
  }

  private static OAuth2AuthenticationException rejected() {
    return new OAuth2AuthenticationException(new OAuth2Error("access_denied"));
  }

  Membership current() {
    var authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication == null) throw new AccessDeniedException("Sign in required");
    if (!(authentication.getPrincipal() instanceof MemberPrincipal user)) throw new Revoked();
    return memberships
        .findByIdAndActiveTrue(user.membershipId)
        .filter(member -> user.getIssuer().toString().equals(member.issuer))
        .filter(member -> user.getSubject().equals(member.subject))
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
    return analyst().id;
  }

  public String requireAnalystAlias() {
    return "Analyst " + analyst().aliasNumber;
  }

  private Membership analyst() {
    var member = current();
    if (!member.analyst) throw new AccessDeniedException("Analyst required");
    return member;
  }
}
