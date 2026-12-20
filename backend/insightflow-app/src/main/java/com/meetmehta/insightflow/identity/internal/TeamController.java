package com.meetmehta.insightflow.identity.internal;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/team")
class TeamController {
  private final TeamService team;

  TeamController(TeamService team) {
    this.team = team;
  }

  @GetMapping
  List<TeamService.Member> list() {
    return team.list();
  }

  @PutMapping("/{id}/admin")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void promote(@PathVariable UUID id) {
    team.setAdministrator(id, true);
  }

  @DeleteMapping("/{id}/admin")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void demote(@PathVariable UUID id) {
    team.setAdministrator(id, false);
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void remove(@PathVariable UUID id) {
    team.remove(id);
  }
}
