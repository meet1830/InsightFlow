package com.meetmehta.insightflow.analytics.internal;

import com.meetmehta.insightflow.analytics.api.SchemaDiscovery;
import java.util.List;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
class SchemaController {
  private final SchemaDiscovery discovery;

  SchemaController(SchemaDiscovery discovery) {
    this.discovery = discovery;
  }

  @GetMapping("/api/v1/schema")
  ResponseEntity<List<SchemaDiscovery.Table>> schema() {
    try {
      return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(discovery.discover());
    } catch (SchemaDiscovery.Unavailable failure) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Schema unavailable");
    }
  }
}
