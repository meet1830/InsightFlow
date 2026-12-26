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
  private final Investigations runs;
  private final ProgressStream streams;

  QuestionController(QuestionService service, Investigations runs, ProgressStream streams) {
    this.runs = runs;
    this.streams = streams;
    this.service = service;
  }

  @PostMapping
  @ResponseStatus(HttpStatus.ACCEPTED)
  QuestionService.Version ask(@RequestBody JsonNode body) {
    if (body.size() != 1 || !body.path("question").isString())
      throw new QuestionService.Failure(HttpStatus.BAD_REQUEST, "Supply only a text question.");
    return service.ask(body.path("question").asString());
  }

  @PostMapping("/{id}/versions")
  @ResponseStatus(HttpStatus.ACCEPTED)
  QuestionService.Version submit(@PathVariable UUID id, @RequestBody JsonNode body) {
    var version = body.path("expectedVersion");
    var base = body.path("baseVersion");
    boolean reply = body.has("reply");
    var text = body.path(reply ? "reply" : "question");
    if (!version.isInt()
        || version.asInt() < 1
        || (!base.isMissingNode()
            && (!base.isInt() || base.asInt() < 1 || base.asInt() > version.asInt()))
        || (!text.isMissingNode() && !text.isString())
        || body.size() != 1 + (base.isMissingNode() ? 0 : 1) + (text.isMissingNode() ? 0 : 1))
      throw new QuestionService.Failure(
          HttpStatus.BAD_REQUEST,
          "Supply the current version, optional base version and at most one reply or edited question.");
    return service.submit(
        id,
        version.asInt(),
        base.isMissingNode() ? version.asInt() : base.asInt(),
        text.isMissingNode() ? null : text.asString(),
        reply);
  }

  @GetMapping("/{id}/branches")
  java.util.List<Integer> branches(@PathVariable UUID id) {
    return service.branches(id);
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

  @PostMapping("/{id}/versions/{version}/cancel")
  QuestionService.Version cancel(@PathVariable UUID id, @PathVariable int version) {
    runs.cancel(new Investigations.Key(id, version));
    return service.read(id, version);
  }

  @GetMapping("/{id}/versions/{version}/events")
  org.springframework.web.servlet.mvc.method.annotation.SseEmitter events(
      @PathVariable UUID id,
      @PathVariable int version,
      jakarta.servlet.http.HttpSession session,
      jakarta.servlet.http.HttpServletResponse response)
      throws java.io.IOException {
    response.setHeader("X-Accel-Buffering", "no");
    return streams.open(new Investigations.Key(id, version), session.getId());
  }

  @GetMapping
  QuestionService.History history(
      @RequestParam(required = false) UUID cursor, @RequestParam(defaultValue = "") String q) {
    return service.history(cursor, q.strip());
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
