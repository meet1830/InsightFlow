package com.meetmehta.insightflow.identity.internal;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class TeamService {
  private final TeamAccess access;
  private final Memberships memberships;

  TeamService(TeamAccess access, Memberships memberships) {
    this.access = access;
    this.memberships = memberships;
  }

  record Member(UUID id, String email, boolean administrator, boolean analyst, boolean self) {}

  @Transactional(readOnly = true)
  public List<Member> list() {
    UUID caller = access.requireAdministrator();
    return memberships.findByActiveTrueAndBootstrapIsNullOrderByEmail().stream()
        .map(m -> new Member(m.id, m.email, m.administrator, m.analyst, m.id.equals(caller)))
        .toList();
  }

  @Transactional
  public void setAdministrator(UUID id, boolean administrator) {
    target(id).administrator = administrator;
  }

  @Transactional
  public void remove(UUID id) {
    target(id).active = false;
  }

  private Membership target(UUID id) {
    UUID caller = access.requireAdministrator();
    var member =
        memberships
            .lockVisible(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    if (caller.equals(id)) throw new ResponseStatusException(HttpStatus.CONFLICT);
    return member;
  }
}
