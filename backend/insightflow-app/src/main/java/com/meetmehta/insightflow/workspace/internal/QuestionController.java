package com.meetmehta.insightflow.workspace.internal;

import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/questions")
class QuestionController {
  private final QuestionService service;

  QuestionController(QuestionService service) {
    this.service = service;
  }

  @PostMapping
  QuestionService.Version ask(@RequestBody JsonNode body) {
    if (body.size() != 1 || !body.path("question").isString())
      throw new QuestionService.Failure(HttpStatus.BAD_REQUEST, "Supply only a text question.");
    return service.ask(body.path("question").asString());
  }

  @PostMapping("/{id}/versions")
  QuestionService.Version submit(@PathVariable UUID id, @RequestBody JsonNode body) {
    var version = body.path("expectedVersion");
    boolean edit = body.has("question");
    if (!version.isInt()
        || version.asInt() < 1
        || body.size() != (edit ? 2 : 1)
        || (edit && !body.path("question").isString()))
      throw new QuestionService.Failure(
          HttpStatus.BAD_REQUEST, "Supply the current version and optionally an edited question.");
    return service.submit(id, version.asInt(), edit ? body.path("question").asString() : null);
  }

  @PostMapping("/{id}/glossary")
  QuestionService.Version decide(@PathVariable UUID id, @RequestBody JsonNode body) {
    var version = body.path("expectedVersion");
    var action = body.path("decision");
    if (body.size() == 2 && version.isInt() && version.asInt() > 0 && action.isString()) {
      for (var decision : QuestionService.Decision.values()) {
        if (decision.name().equals(action.asString()))
          return service.decide(id, version.asInt(), decision);
      }
    }
    throw new QuestionService.Failure(
        HttpStatus.BAD_REQUEST, "Supply the current version and a glossary decision.");
  }

  @GetMapping
  QuestionService.History history(@RequestParam(required = false) UUID cursor) {
    return service.history(cursor);
  }

  @GetMapping("/{id}")
  QuestionService.Version read(
      @PathVariable UUID id, @RequestParam(required = false) Integer version) {
    return service.read(id, version);
  }

  @ExceptionHandler(QuestionService.Failure.class)
  ProblemDetail failure(QuestionService.Failure failure) {
    var problem = ProblemDetail.forStatusAndDetail(failure.status, failure.getMessage());
    problem.setProperty("errorCode", failure.status.name());
    problem.setProperty("requestId", MDC.get("requestId"));
    if (failure.conversationId != null) {
      problem.setProperty("conversationId", failure.conversationId);
      problem.setProperty("version", failure.version);
    }
    return problem;
  }
}
