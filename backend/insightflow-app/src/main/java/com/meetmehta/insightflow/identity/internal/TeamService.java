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

  record Member(
      UUID id,
      String email,
      boolean administrator,
      boolean analyst,
      boolean signedInBefore,
      boolean removable) {}

  @Transactional(readOnly = true)
  public List<Member> list() {
    UUID caller = access.requireAdministrator();
    return memberships.findByActiveTrueOrderByEmail().stream()
        .map(
            m ->
                new Member(
                    m.id,
                    m.email,
                    m.administrator,
                    m.analyst,
                    m.subject != null,
                    removable(m, caller)))
        .toList();
  }

  @Transactional
  public void add(String email) {
    access.requireAdministrator();
    if (memberships.addAnalyst(TeamAccess.normalize(email)) == 0)
      throw new ResponseStatusException(HttpStatus.CONFLICT);
  }

  @Transactional
  public void remove(UUID id) {
    UUID caller = access.requireAdministrator();
    var target =
        memberships
            .lockActive(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    if (!removable(target, caller)) throw new ResponseStatusException(HttpStatus.CONFLICT);
    target.active = false;
  }

  private boolean removable(Membership member, UUID caller) {
    return !member.id.equals(caller) && !Boolean.TRUE.equals(member.bootstrap);
  }
}
