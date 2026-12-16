package com.meetmehta.insightflow.conversation.internal;

import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/conversations")
class ConversationController {
  private final ConversationService service;

  ConversationController(ConversationService service) {
    this.service = service;
  }

  @GetMapping
  List<ConversationSummary> list() {
    return service.list();
  }

  @GetMapping("/{id}")
  ConversationSummary read(@PathVariable String id) {
    return service.read(id);
  }
}
