package com.meetmehta.insightflow.knowledge.api;

import com.meetmehta.insightflow.analytics.api.MetricDefinition;
import java.util.List;

public interface Glossary {
  List<MetricDefinition> retrieve(String question);
}
