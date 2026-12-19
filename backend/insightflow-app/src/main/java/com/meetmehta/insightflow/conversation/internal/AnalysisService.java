package com.meetmehta.insightflow.conversation.internal;

import com.meetmehta.insightflow.analysis.api.QueryPlanner.*;
import com.meetmehta.insightflow.analytics.api.AnalysisScope;
import com.meetmehta.insightflow.analytics.api.QueryPlan.ShippingState;
import com.meetmehta.insightflow.conversation.internal.Analysis.Snapshot;
import com.meetmehta.insightflow.conversation.internal.Analysis.Stage;
import com.meetmehta.insightflow.identity.api.CurrentUser;
import java.util.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.JsonNode;

@Service
@PreAuthorize("hasRole('ANALYST')")
class AnalysisService {
  private final CurrentUser user;
  private final ConversationService conversations;
  private final AnalysisStore store;
  private final AnalysisWorker worker;
  private final AnalysisEvents events;
  private final AnalysisScope scope;

  AnalysisService(
      CurrentUser user,
      ConversationService conversations,
      AnalysisStore store,
      AnalysisWorker worker,
      AnalysisEvents events,
      AnalysisScope scope) {
    this.user = user;
    this.conversations = conversations;
    this.store = store;
    this.worker = worker;
    this.events = events;
    this.scope = scope;
  }

  public Snapshot submit(String question) {
    var snapshot = store.create(user.key(), question);
    worker.submit(Long.parseLong(snapshot.analysisId()), question, null);
    return snapshot;
  }

  public Snapshot reply(long conversationId, long lastAnalysisId, String question) {
    conversations.read(Long.toString(conversationId));
    var last = store.read(lastAnalysisId);
    if (!last.conversationId().equals(Long.toString(conversationId)))
      throw ConversationService.missing();
    if (last.active())
      throw new org.springframework.web.server.ResponseStatusException(
          org.springframework.http.HttpStatus.CONFLICT);
    // The append lock rejects a changed head before this memory can be used.
    var completed = store.latest(conversationId, List.of(Stage.COMPLETED, Stage.EMPTY));
    var pending =
        store
            .latest(conversationId, List.of(Stage.CLARIFICATION))
            .filter(t -> t.turnNumber() > completed.map(Snapshot::turnNumber).orElse(0))
            .filter(this::visible)
            .map(t -> t.details().pending())
            .orElse(null);
    var base =
        completed
            .filter(this::visible)
            .map(t -> Fields.from(t.details().answer().plan()))
            .orElse(null);
    var snapshot = store.append(conversationId, lastAnalysisId, question);
    worker.submit(Long.parseLong(snapshot.analysisId()), question, new Memory(base, pending));
    return snapshot;
  }

  public List<Snapshot> turns(long conversationId, int before) {
    conversations.read(Long.toString(conversationId));
    return store.turns(conversationId, before).stream()
        .map(
            t ->
                visible(t)
                    ? t
                    : new Snapshot(
                        t.analysisId(),
                        t.conversationId(),
                        t.question(),
                        t.turnNumber(),
                        t.sequence(),
                        Stage.DENIED,
                        false,
                        0,
                        Analysis.Details.message("Answer outside current access.")))
        .toList();
  }

  private boolean visible(Snapshot snapshot) {
    var details = snapshot.details();
    var pending = details.pending();
    return (details.answer() == null || scope.covers(details.answer().effectiveStates()))
        && (details.previous() == null || scope.covers(details.previous().effectiveStates()))
        && (pending == null
            || pending.state() == ShippingState.ALL_AUTHORIZED
            || scope.covers(Set.of(pending.state())));
  }

  public Snapshot read(long id) {
    var snapshot = store.read(id);
    conversations.read(snapshot.conversationId());
    if (!visible(snapshot)) throw ConversationService.missing();
    return snapshot;
  }

  public Snapshot cancel(long id) {
    read(id);
    return worker.cancel(id);
  }

  public SseEmitter subscribe(long id) {
    read(id);
    return events.subscribe(id, store);
  }

  public List<JsonNode> rows(long id, int offset) {
    if (read(id).stage() != Analysis.Stage.COMPLETED) throw ConversationService.missing();
    return store.rows(id, offset);
  }
}
