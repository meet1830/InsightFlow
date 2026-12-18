package com.meetmehta.insightflow.identity.internal;

import com.meetmehta.insightflow.analytics.api.SourceHealth;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

@Service
class AdministrationService {
  private final SourceHealth source;

  AdministrationService(SourceHealth source) {
    this.source = source;
  }

  @PreAuthorize("hasRole('ADMIN')")
  public Map<String, String> summary() {
    return Map.of(
        "sourceStatus",
        source.available() ? "Analytics database available" : "Analytics database unavailable");
  }
}
