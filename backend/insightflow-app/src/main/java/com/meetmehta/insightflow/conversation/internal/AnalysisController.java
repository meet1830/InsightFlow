package com.meetmehta.insightflow.conversation.internal;

import com.meetmehta.insightflow.conversation.internal.Analysis.Snapshot;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/analyses")
class AnalysisController {
  private final AnalysisService service;

  AnalysisController(AnalysisService service) {
    this.service = service;
  }

  record Request(@NotBlank @Size(max = 4000) String question) {}

  @PostMapping
  @ResponseStatus(HttpStatus.ACCEPTED)
  Snapshot submit(@Valid @RequestBody Request request) {
    return service.submit(request.question().strip());
  }

  record Reply(@NotBlank @Size(max = 4000) String question, @Positive long lastAnalysisId) {}

  @PostMapping("/threads/{conversationId}")
  @ResponseStatus(HttpStatus.ACCEPTED)
  Snapshot reply(@PathVariable long conversationId, @Valid @RequestBody Reply request) {
    return service.reply(conversationId, request.lastAnalysisId(), request.question().strip());
  }

  @GetMapping("/threads/{conversationId}")
  List<Snapshot> turns(
      @PathVariable long conversationId,
      @RequestParam(defaultValue = "2147483647") @Positive int before) {
    return service.turns(conversationId, before);
  }

  @GetMapping("/{id}")
  Snapshot read(@PathVariable long id) {
    return service.read(id);
  }

  @PostMapping("/{id}/cancel")
  Snapshot cancel(@PathVariable long id) {
    return service.cancel(id);
  }

  @GetMapping(value = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  SseEmitter events(@PathVariable long id) {
    return service.subscribe(id);
  }

  @GetMapping("/{id}/rows")
  List<JsonNode> rows(@PathVariable long id, @RequestParam(defaultValue = "0") @Min(0) int offset) {
    return service.rows(id, offset);
  }
}
