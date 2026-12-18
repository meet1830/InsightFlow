package com.meetmehta.insightflow.analysis.internal;

import com.meetmehta.insightflow.analytics.api.SchemaCatalog.Snapshot;

interface SchemaContextProvider {
  Snapshot getContext(String question);
}
