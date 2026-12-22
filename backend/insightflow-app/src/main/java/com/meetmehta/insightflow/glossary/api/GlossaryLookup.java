package com.meetmehta.insightflow.glossary.api;

import java.util.List;
import java.util.UUID;

public interface GlossaryLookup {
  record Definition(UUID id, long version, String term, String definition) {}

  List<Definition> matching(String question);
}
