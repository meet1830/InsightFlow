package com.meetmehta.insightflow.glossary.internal;

import com.meetmehta.insightflow.glossary.internal.GlossaryService.*;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.dao.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/glossary")
class GlossaryController {
  private final GlossaryService service;

  GlossaryController(GlossaryService service) {
    this.service = service;
  }

  @GetMapping
  Results search(
      @RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "0") int page) {
    return service.search(q, page);
  }

  @GetMapping("/{id}")
  Entry read(@PathVariable UUID id) {
    return service.read(id);
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  Entry create(@RequestBody JsonNode body) {
    validate(body, 2);
    return service.create(body.get("term").asString(), body.get("definition").asString());
  }

  @PutMapping("/{id}")
  Entry update(@PathVariable UUID id, @RequestBody JsonNode body) {
    validate(body, 3);
    var version = body.path("version");
    if (!version.isIntegralNumber() || !version.canConvertToLong() || version.asLong() < 0)
      throw Failure.invalid();
    return service.update(
        id, version.asLong(), body.get("term").asString(), body.get("definition").asString());
  }

  private void validate(JsonNode body, int size) {
    if (body.size() != size || !body.path("term").isString() || !body.path("definition").isString())
      throw Failure.invalid();
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(@PathVariable UUID id, @RequestParam long version) {
    service.delete(id, version);
  }

  @ExceptionHandler(OptimisticLockingFailureException.class)
  ProblemDetail stale() {
    return failure(Failure.stale());
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  ProblemDetail duplicate(DataIntegrityViolationException error) {
    if (!(error.getMostSpecificCause() instanceof java.sql.SQLException sql)
        || !"23505".equals(sql.getSQLState())) throw error;
    return failure(new Failure(HttpStatus.CONFLICT, "DUPLICATE", "That term already exists."));
  }

  @ExceptionHandler(Failure.class)
  ProblemDetail failure(Failure failure) {
    var problem = ProblemDetail.forStatusAndDetail(failure.status, failure.getMessage());
    problem.setProperty("errorCode", failure.code);
    problem.setProperty("requestId", MDC.get("requestId"));
    return problem;
  }
}
