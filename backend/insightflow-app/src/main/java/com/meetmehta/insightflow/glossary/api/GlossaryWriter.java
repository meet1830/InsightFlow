package com.meetmehta.insightflow.glossary.api;

import com.meetmehta.insightflow.glossary.api.GlossaryLookup.Definition;

public interface GlossaryWriter {
  record Proposal(String term, String definition, Definition previous) {}

  class Changed extends RuntimeException {}

  void confirm(Proposal proposal);
}
