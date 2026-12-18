package com.meetmehta.insightflow.conversation.internal;

import com.meetmehta.insightflow.analytics.api.AnalysisScope;
import com.meetmehta.insightflow.conversation.internal.Analysis.Snapshot;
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
    worker.submit(Long.parseLong(snapshot.analysisId()), question);
    return snapshot;
  }

  public Snapshot read(long id) {
    conversations.read(Long.toString(id));
    var snapshot = store.read(id);
    var answer = snapshot.details().answer();
    if (answer != null && !scope.covers(answer.effectiveStates()))
      throw ConversationService.missing();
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
