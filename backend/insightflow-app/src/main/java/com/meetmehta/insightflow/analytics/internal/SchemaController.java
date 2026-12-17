package com.meetmehta.insightflow.analytics.internal;

import com.meetmehta.insightflow.analytics.api.SchemaCatalog;
import com.meetmehta.insightflow.platform.api.ApiProblems;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/schema")
class SchemaController {
  private final SchemaService service;

  SchemaController(SchemaService service) {
    this.service = service;
  }

  @GetMapping
  SchemaCatalog.Snapshot inspect() {
    return service.inspect();
  }

  @PostMapping("/refresh")
  SchemaCatalog.Snapshot refresh() {
    return service.refresh();
  }

  @ExceptionHandler(SchemaCatalog.Unavailable.class)
  ProblemDetail unavailable() {
    return ApiProblems.create(HttpStatus.SERVICE_UNAVAILABLE);
  }
}
