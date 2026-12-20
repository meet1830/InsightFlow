package com.meetmehta.insightflow.identity.internal;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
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

  record Admission(@NotBlank @Email @Size(max = 254) String email) {
    Admission {
      if (email != null) email = email.strip();
    }

    @JsonAnySetter
    void rejectExtraField(String name, Object value) {
      throw new IllegalArgumentException("Only email is accepted");
    }
  }

  @GetMapping
  List<TeamService.Member> list() {
    return team.list();
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  void add(@Valid @RequestBody Admission admission) {
    team.add(admission.email());
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void remove(@PathVariable UUID id) {
    team.remove(id);
  }
}
