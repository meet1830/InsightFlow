package com.meetmehta.insightflow.identity.internal;

import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

@Service
class AdministrationService {
  @PreAuthorize("hasRole('ADMIN')")
  public Map<String, String> summary() {
    return Map.of("sourceStatus", "No analytics source configured");
  }
}
