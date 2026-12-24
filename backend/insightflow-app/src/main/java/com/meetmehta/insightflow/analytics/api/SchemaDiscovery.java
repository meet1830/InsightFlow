package com.meetmehta.insightflow.analytics.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

public interface SchemaDiscovery {
  List<Table> discover();

  record Name(String schema, String table) {}

  record Table(
      Name name,
      String description,
      List<Column> columns,
      List<Key> keys,
      List<ForeignKey> foreignKeys) {
    public Table {
      columns = List.copyOf(columns);
      keys = List.copyOf(keys);
      foreignKeys = List.copyOf(foreignKeys);
    }
  }

  record Column(
      String name,
      String type,
      boolean nullable,
      String description,
      @JsonInclude(JsonInclude.Include.NON_EMPTY) List<String> allowedValues) {
    public Column {
      allowedValues = List.copyOf(allowedValues);
    }

    public Column(String name, String type, boolean nullable, String description) {
      this(name, type, nullable, description, List.of());
    }
  }

  record Key(String name, boolean primary, List<String> columns) {
    public Key {
      columns = List.copyOf(columns);
    }
  }

  record ForeignKey(String name, Name target, List<ColumnPair> columns) {
    public ForeignKey {
      columns = List.copyOf(columns);
    }
  }

  record ColumnPair(String source, String target) {}

  final class Unavailable extends RuntimeException {
    public Unavailable() {
      super("Analytics schema unavailable.");
    }
  }
}
