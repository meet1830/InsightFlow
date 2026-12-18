package com.meetmehta.insightflow.analysis.internal;

import com.meetmehta.insightflow.analytics.api.SchemaCatalog;
import com.meetmehta.insightflow.analytics.api.SchemaCatalog.*;
import java.io.IOException;
import java.util.Properties;
import java.util.Set;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.stereotype.Component;

@Component
class FullSchemaContextProvider implements SchemaContextProvider {
  private static final Set<String> REQUIRED =
      Set.of(
          "customers",
          "orders",
          "order_items",
          "regions",
          "returns",
          "payments",
          "products",
          "categories");
  private static final Set<String> TYPES =
      Set.of("integer", "text", "numeric(12,2)", "timestamp with time zone");
  private final SchemaCatalog catalog;
  private final Properties descriptions;

  FullSchemaContextProvider(SchemaCatalog catalog) throws IOException {
    this.catalog = catalog;
    descriptions =
        PropertiesLoaderUtils.loadProperties(new ClassPathResource("prompts/schema-v2.properties"));
  }

  @Override
  public Snapshot getContext(String question) {
    var snapshot = catalog.forPlanning();
    if (!snapshot.tables().stream().map(Table::name).toList().containsAll(REQUIRED))
      throw new Unavailable();
    // Discovery validates identifiers and foreign keys. Never forward mutable catalog comments.
    return new Snapshot(
        snapshot.version(),
        snapshot.refreshedAt(),
        snapshot.tables().stream().map(this::reviewedTable).toList());
  }

  private Table reviewedTable(Table table) {
    return new Table(
        table.name(),
        description(table.name()),
        table.columns().stream().map(column -> reviewedColumn(table.name(), column)).toList());
  }

  private Column reviewedColumn(String table, Column column) {
    if (!TYPES.contains(column.type())) throw new Unavailable();
    return new Column(
        column.name(),
        column.type(),
        description(table + "." + column.name()),
        column.nullable(),
        column.primaryKey(),
        column.unique(),
        column.references());
  }

  private String description(String key) {
    String text = descriptions.getProperty(key);
    if (text == null || text.isBlank()) throw new Unavailable();
    return text;
  }
}
