package com.meetmehta.insightflow.identity.api;

import java.util.UUID;

public interface Access {
  UUID requireAdministrator();

  UUID requireAnalyst();

  String requireAnalystAlias();
}
