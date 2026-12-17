package com.meetmehta.insightflow.analytics.api;

import java.time.Instant;
import java.util.List;

public interface SchemaCatalog {
  Snapshot forPlanning();

  record Snapshot(String version, Instant refreshedAt, List<Table> tables) {
    public Snapshot {
      tables = List.copyOf(tables);
    }
  }

  record Table(String name, String description, List<Column> columns) {
    public Table {
      columns = List.copyOf(columns);
    }
  }

  record Column(
      String name,
      String type,
      String description,
      boolean nullable,
      boolean primaryKey,
      boolean unique,
      String references) {}

  final class Unavailable extends RuntimeException {}
}
