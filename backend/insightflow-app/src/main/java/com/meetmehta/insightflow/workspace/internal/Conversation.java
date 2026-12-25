package com.meetmehta.insightflow.workspace.internal;

import com.meetmehta.insightflow.generation.api.SqlGenerator.*;
import com.meetmehta.insightflow.workspace.internal.QuestionService.*;
import java.util.*;
import tools.jackson.databind.ObjectMapper;

// One instance per job. Only a completed version publishes its updated memory.
final class Conversation {
  record Memory(
      Map<String, String> scope,
      List<String> recent,
      List<String> terms,
      List<String> changes,
      Integer source,
      String unresolved) {}

  private final ObjectMapper json;
  private final String question;
  private final Map<String, Object> input = new LinkedHashMap<>();
  private final Map<String, String> scope = new LinkedHashMap<>();
  private final List<String> changes = new ArrayList<>();
  private final List<String> recent = new ArrayList<>();
  private final Set<String> terms = new LinkedHashSet<>();
  private Integer source;
  private String target;
  private String clarification;
  private boolean reply;
  private final Map<UUID, String> priorDefinitions = new HashMap<>();

  Conversation(ObjectMapper json, String question) {
    this.json = json;
    this.question = question;
  }

  void resume(Version parent, Version evidence, boolean synthetic) {
    reply = true;
    var memory = parent.memory();
    if (memory != null) {
      scope.putAll(memory.scope());
      recent.addAll(memory.recent());
      terms.addAll(memory.terms());
      target = memory.unresolved();
    } else {
      String original =
          parent.result() instanceof Answer a
              ? a.question()
              : ((Notice) parent.result()).question();
      scope.put("request", original);
      recent.add(original);
    }
    input.put("scope", new LinkedHashMap<>(scope));
    if (parent.result() instanceof Notice notice) {
      if (notice.type() == Kind.EXPLANATION) input.put("previousExplanation", notice.detail());
      else input.put("pendingClarification", notice.clarification());
    }
    if (parent.result() instanceof Answer a
        && a.investigation() != null
        && a.investigation().clarification() != null)
      input.put("pendingClarification", a.investigation().clarification());
    if (evidence.result() instanceof Answer answer) {
      source = evidence.version();
      var tables = new ArrayList<Answer>();
      tables.add(answer);
      if (answer.investigation() != null) tables.addAll(answer.investigation().following());
      for (var table : tables)
        table
            .definitions()
            .forEach(
                d -> {
                  terms.add(d.term());
                  priorDefinitions.put(d.id(), d.definition());
                });
      input.put("measuresAndTerms", terms);
      if (answer.assumptions() != null) input.put("assumptions", answer.assumptions());
      String response =
          SavedReferences.NEED_CHECK.equals(input.get("pendingClarification"))
                  && question.matches("[1-3]")
              ? "check " + question
              : question;
      String request = target == null ? response : target + " " + response;
      if (target != null) input.put("unresolvedRequest", target);
      target = request;
      clarification = SavedReferences.select(request, tables, input, synthetic);
      if (clarification != null) {
        if (!SavedReferences.NEED_CHECK.equals(clarification)) target = null;
        return;
      }
      if (synthetic
          && answer.investigation() != null
          && answer.investigation().findings() != null) {
        var f = answer.investigation().findings();
        input.put(
            "priorEvidence",
            new Findings(f.measured().stream().limit(3).toList(), null, f.limitations()));
      }
    }
    var messages = new ArrayList<>(recent);
    input.put("recent", messages);
    while (!messages.isEmpty() && oversized()) messages.removeFirst();
    if (oversized()) input.remove("priorEvidence");
    if (oversized()) {
      target = null;
      clarification = "Please narrow the reference or use Edit to shorten the analytical scope.";
    }
  }

  private boolean oversized() {
    return json.writeValueAsBytes(input).length > 8192;
  }

  String clarification() {
    return clarification;
  }

  Turn turn() {
    var lookup = new ArrayList<>(scope.values());
    lookup.addAll(terms);
    return new Turn(input, String.join("\n", lookup), this::update);
  }

  private void update(List<Change> updates) {
    for (var change : updates) {
      String key = change.field(), value = change.value().strip();
      String old = value.isEmpty() ? scope.remove(key) : scope.put(key, value);
      if (reply && !Objects.equals(old, value) && (old != null || !value.isEmpty()))
        changes.add(
            key + " · " + (old == null ? "" : old + " → ") + (value.isEmpty() ? "removed" : value));
    }
    // Retain the original objective if generation omitted optional fields.
    if (updates.isEmpty() && !reply) scope.put("request", question);
  }

  Memory finish(Result result) {
    if (result instanceof Answer a) {
      var current = new LinkedHashSet<String>();
      var tables = new ArrayList<Answer>();
      tables.add(a);
      if (a.investigation() != null) tables.addAll(a.investigation().following());
      for (var table : tables)
        for (var d : table.definitions()) {
          if (current.add(d.term())
              && priorDefinitions.containsKey(d.id())
              && !Objects.equals(priorDefinitions.get(d.id()), d.definition()))
            changes.add("Updated definition · " + d.term() + " · " + d.definition());
        }
      terms.clear();
      terms.addAll(current);
    }
    if (reply && changes.isEmpty() && result instanceof Answer)
      changes.add("Recalculated using the previous scope and your reply.");
    recent.add(question);
    if (recent.size() > 2) recent.removeFirst();
    boolean pending = result instanceof Notice;
    return new Memory(
        scope,
        recent,
        List.copyOf(terms),
        changes,
        pending ? source : null,
        result instanceof Notice n && n.type() == Kind.CLARIFICATION ? target : null);
  }
}
