package com.meetmehta.insightflow.analytics.internal;

import com.meetmehta.insightflow.analytics.api.SchemaCatalog.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;

class PostgresDiscovery {
  private static final Logger log = LoggerFactory.getLogger(PostgresDiscovery.class);
  private static final Map<String, Set<String>> COLUMNS =
      Map.of(
          "regions", Set.of("id", "state_name"),
          "customers", Set.of("id", "segment"),
          "categories", Set.of("id", "name"),
          "products", Set.of("id", "category_id", "name"),
          "orders", Set.of("id", "customer_id", "shipping_region_id", "placed_at", "status"),
          "order_items", Set.of("id", "order_id", "product_id", "quantity", "unit_price"),
          "payments", Set.of("id", "order_id", "amount", "status"),
          "returns", Set.of("id", "item_id", "quantity", "refund_amount", "status", "settled_at"));

  private static final Map<String, String> REFERENCES =
      Map.of(
          "products.category_id", "categories.id",
          "orders.customer_id", "customers.id",
          "orders.shipping_region_id", "regions.id",
          "order_items.order_id", "orders.id",
          "order_items.product_id", "products.id",
          "payments.order_id", "orders.id",
          "returns.item_id", "order_items.id");

  // One statement gives a consistent view. Only single-column keys are supported by F003.
  private static final String SQL =
      """
    SELECT t.relname, obj_description(t.oid, 'pg_class') AS table_comment,
           a.attname, format_type(a.atttypid, a.atttypmod) AS column_type,
           col_description(t.oid, a.attnum) AS column_comment, NOT a.attnotnull AS nullable,
           EXISTS (SELECT 1 FROM pg_constraint k WHERE k.conrelid = t.oid
                   AND k.conkey = ARRAY[a.attnum] AND k.contype = 'p') AS primary_key,
           EXISTS (SELECT 1 FROM pg_constraint k WHERE k.conrelid = t.oid
                   AND k.conkey = ARRAY[a.attnum] AND k.contype IN ('p','u')) AS unique_key,
           (SELECT target.relname || '.' || dest.attname
              FROM pg_constraint fk
              JOIN pg_class target ON target.oid = fk.confrelid
              JOIN pg_attribute dest ON dest.attrelid = target.oid AND dest.attnum = fk.confkey[1]
             WHERE fk.conrelid = t.oid AND fk.conkey = ARRAY[a.attnum] AND fk.contype = 'f'
               AND target.relnamespace = t.relnamespace
               AND t.relname || '.' || a.attname IN (:sources)
               AND target.relname || '.' || dest.attname IN (:targets)) AS reference
      FROM pg_class t
      JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum > 0 AND NOT a.attisdropped
     WHERE t.relnamespace = 'analytics'::regnamespace AND t.relkind = 'r'
       AND t.relname IN (:tables)
       AND has_schema_privilege(t.relnamespace, 'USAGE')
       AND has_column_privilege(t.oid, a.attnum, 'SELECT')
     ORDER BY t.relname, a.attnum
    """;

  private final JdbcClient jdbc;

  PostgresDiscovery(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  List<Table> read() {
    return jdbc.sql(SQL)
        .param("tables", COLUMNS.keySet())
        .param("sources", REFERENCES.keySet())
        .param("targets", REFERENCES.values())
        .query(this::readTables);
  }

  private List<Table> readTables(ResultSet rows) throws SQLException {
    Map<String, List<Column>> columns = new LinkedHashMap<>();
    Map<String, String> comments = new HashMap<>();
    while (rows.next()) {
      String table = rows.getString("relname");
      String name = rows.getString("attname");
      if (!COLUMNS.get(table).contains(name)) continue;
      comments.put(table, requiredDescription(rows.getString("table_comment")));
      columns
          .computeIfAbsent(table, ignored -> new ArrayList<>())
          .add(readColumn(rows, table, name));
    }
    validateCompleteness(columns);
    return columns.entrySet().stream()
        .map(entry -> new Table(entry.getKey(), comments.get(entry.getKey()), entry.getValue()))
        .toList();
  }

  private Column readColumn(ResultSet row, String table, String name) throws SQLException {
    String reference = row.getString("reference");
    if (!Objects.equals(REFERENCES.get(table + "." + name), reference)) {
      log.warn("Schema discovery failed category=RELATIONSHIP_MISMATCH");
      throw new Unavailable();
    }
    return new Column(
        name,
        row.getString("column_type"),
        requiredDescription(row.getString("column_comment")),
        row.getBoolean("nullable"),
        row.getBoolean("primary_key"),
        row.getBoolean("unique_key"),
        reference);
  }

  private void validateCompleteness(Map<String, List<Column>> columns) {
    COLUMNS.forEach(
        (name, expected) -> {
          if (columns.getOrDefault(name, List.of()).size() != expected.size()) {
            log.warn("Schema discovery failed category=MISSING_OR_INACCESSIBLE_COLUMN");
            throw new Unavailable();
          }
        });
  }

  private String requiredDescription(String description) {
    if (description == null || description.isBlank()) {
      log.warn("Schema discovery failed category=MISSING_DESCRIPTION");
      throw new Unavailable();
    }
    return description;
  }
}
