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
  QuestionService.Result ask(@RequestBody JsonNode body) {
    if (body.size() != 1 || !body.path("question").isString())
      throw new QuestionService.Failure(HttpStatus.BAD_REQUEST, "Supply only a text question.");
    return service.ask(body.path("question").asString());
  }

  @GetMapping
  QuestionService.History history(@RequestParam(required = false) UUID cursor) {
    return service.history(cursor);
  }

  @GetMapping("/{id}")
  QuestionService.Answer read(@PathVariable UUID id) {
    return service.read(id);
  }

  @ExceptionHandler(QuestionService.Failure.class)
  ProblemDetail failure(QuestionService.Failure failure) {
    var problem = ProblemDetail.forStatusAndDetail(failure.status, failure.getMessage());
    problem.setProperty("errorCode", failure.status.name());
    problem.setProperty("requestId", MDC.get("requestId"));
    return problem;
  }
}
