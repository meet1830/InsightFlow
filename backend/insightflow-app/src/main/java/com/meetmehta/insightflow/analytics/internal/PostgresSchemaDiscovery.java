package com.meetmehta.insightflow.analytics.internal;

import com.meetmehta.insightflow.analytics.api.SchemaDiscovery;
import com.meetmehta.insightflow.identity.api.Access;
import com.meetmehta.insightflow.work.api.Cancellation;
import java.util.*;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.*;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class PostgresSchemaDiscovery implements SchemaDiscovery {
  private static final String TABLES =
      """
      WITH visible AS (
        SELECT c.oid, n.nspname, c.relname
        FROM pg_catalog.pg_class c
        JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace
        WHERE c.relkind IN ('r', 'p')
          AND n.nspname !~ '^pg_' AND n.nspname <> 'information_schema'
          AND has_schema_privilege(n.oid, 'USAGE')
          AND has_table_privilege(c.oid, 'SELECT')
      )
      """;

  private static final String COLUMNS =
      TABLES
          + """
      SELECT v.oid, v.nspname, v.relname, obj_description(v.oid, 'pg_class') AS description,
             a.attname, format_type(a.atttypid, a.atttypmod) AS type,
             NOT a.attnotnull AS nullable, col_description(v.oid, a.attnum) AS comment,
             quote_ident(a.attname) AS identifier,
             CASE WHEN checks.total = 1 AND a.atttypid = 'text'::regtype
                  THEN checks.expression END AS text_check,
             CASE WHEN checks.total = 0 AND t.typtype = 'e'
                  THEN ARRAY(SELECT e.enumlabel::text FROM pg_catalog.pg_enum e
                             WHERE e.enumtypid = t.oid ORDER BY e.enumsortorder LIMIT 33)
             END AS labels
      FROM visible v
      LEFT JOIN pg_catalog.pg_attribute a
        ON a.attrelid = v.oid AND a.attnum > 0 AND NOT a.attisdropped
      LEFT JOIN pg_catalog.pg_type t ON t.oid = a.atttypid
      LEFT JOIN LATERAL (
        SELECT count(*) AS total,
               min(pg_get_expr(k.conbin, k.conrelid)) FILTER (
                 WHERE k.convalidated AND cardinality(k.conkey) = 1
               ) AS expression
        FROM pg_catalog.pg_constraint k
        WHERE k.conrelid = v.oid AND k.contype = 'c' AND a.attnum = ANY(k.conkey)
      ) checks ON true
      ORDER BY v.nspname, v.relname, a.attnum
      """;

  private static final String KEYS =
      TABLES
          + """
      SELECT k.conrelid, k.conname, k.contype, k.confrelid,
             src.attname AS source, dst.attname AS target
      FROM pg_catalog.pg_constraint k
      JOIN visible v ON v.oid = k.conrelid
      LEFT JOIN visible ref ON ref.oid = k.confrelid
      CROSS JOIN LATERAL generate_subscripts(k.conkey, 1) AS pos(i)
      JOIN pg_catalog.pg_attribute src ON src.attrelid = v.oid AND src.attnum = k.conkey[pos.i]
      LEFT JOIN pg_catalog.pg_attribute dst ON dst.attrelid = ref.oid AND dst.attnum = k.confkey[pos.i]
      WHERE k.contype IN ('p','u') OR (k.contype = 'f' AND ref.oid IS NOT NULL)
      ORDER BY k.conrelid, k.conname, pos.i
      """;

  private final Access access;
  private final JdbcTemplate jdbc;
  private final TransactionTemplate transaction;

  PostgresSchemaDiscovery(Access access, @Qualifier("analyticsJdbc") JdbcTemplate jdbc) {
    this.access = access;
    this.jdbc = jdbc;
    transaction = new TransactionTemplate(new JdbcTransactionManager(jdbc.getDataSource()));
    transaction.setReadOnly(true);
    transaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
  }

  @Override
  public List<Table> discover() {
    access.requireAnalyst();
    try {
      return transaction.execute(status -> readTables());
    } catch (DataAccessException | TransactionException failure) {
      throw new Unavailable();
    }
  }

  private void readCatalog(String sql, RowCallbackHandler handler) {
    jdbc.execute(
        (StatementCallback<Void>)
            statement -> {
              statement.setQueryTimeout(30);
              try (var registration = Cancellation.track(statement);
                  var rows = statement.executeQuery(sql)) {
                while (rows.next()) handler.processRow(rows);
              }
              return null;
            });
  }

  private List<Table> readTables() {
    var tables = new LinkedHashMap<Long, TableBuilder>();
    readCatalog(
        COLUMNS,
        (RowCallbackHandler)
            row -> {
              long id = row.getLong("oid");
              if (!tables.containsKey(id)) {
                tables.put(
                    id,
                    new TableBuilder(
                        new Name(row.getString("nspname"), row.getString("relname")),
                        row.getString("description")));
              }
              String column = row.getString("attname");
              if (column != null) {
                tables
                    .get(id)
                    .columns
                    .add(
                        new Column(
                            column,
                            row.getString("type"),
                            row.getBoolean("nullable"),
                            row.getString("comment"),
                            allowedValues(row)));
              }
            });
    readCatalog(
        KEYS,
        (RowCallbackHandler)
            row -> {
              var table = tables.get(row.getLong("conrelid"));
              String name = row.getString("conname");
              String source = row.getString("source");
              if ("f".equals(row.getString("contype"))) {
                var target = tables.get(row.getLong("confrelid")).name;
                table
                    .references
                    .computeIfAbsent(new Reference(name, target), ignored -> new ArrayList<>())
                    .add(new ColumnPair(source, row.getString("target")));
              } else {
                table.keys.computeIfAbsent(name, ignored -> new ArrayList<>()).add(source);
                if ("p".equals(row.getString("contype"))) table.primary = name;
              }
            });
    return tables.values().stream().map(TableBuilder::build).toList();
  }

  // Only accept PostgreSQL's entire canonical text IN expression. Never evaluate a
  // constraint or expose arbitrary predicate text. Omit partial or oversized lists.
  private static List<String> allowedValues(java.sql.ResultSet row) throws java.sql.SQLException {
    var labels = row.getArray("labels");
    if (labels != null) {
      try {
        var values = (String[]) labels.getArray();
        return values.length <= 32 ? List.of(values) : List.of();
      } finally {
        labels.free();
      }
    }
    String check = row.getString("text_check");
    if (check == null || check.length() > 4096) return List.of();
    String prefix = "(" + row.getString("identifier") + " = ANY (ARRAY[";
    String suffix = "]))";
    if (!check.startsWith(prefix) || !check.endsWith(suffix)) return List.of();
    String literals = check.substring(prefix.length(), check.length() - suffix.length());
    var choices = new LinkedHashSet<String>();
    var token = TEXT_CHOICE.matcher(literals);
    int start = 0;
    while (token.region(start, literals.length()).lookingAt()) {
      choices.add(token.group(1).replace("''", "'"));
      if (choices.size() > 32) return List.of();
      start = token.end();
      if (start == literals.length()) return List.copyOf(choices);
      if (!literals.startsWith(", ", start)) return List.of();
      start += 2;
    }
    return List.of();
  }

  private static final java.util.regex.Pattern TEXT_CHOICE =
      java.util.regex.Pattern.compile("'((?:[^']|''){1,128})'::text");

  private record Reference(String name, Name target) {}

  private static final class TableBuilder {
    final Name name;
    final String description;
    final List<Column> columns = new ArrayList<>();
    final Map<String, List<String>> keys = new LinkedHashMap<>();
    final Map<Reference, List<ColumnPair>> references = new LinkedHashMap<>();
    String primary;

    TableBuilder(Name name, String description) {
      this.name = name;
      this.description = description;
    }

    Table build() {
      return new Table(
          name,
          description,
          columns,
          keys.entrySet().stream()
              .map(e -> new Key(e.getKey(), e.getKey().equals(primary), e.getValue()))
              .toList(),
          references.entrySet().stream()
              .map(e -> new ForeignKey(e.getKey().name(), e.getKey().target(), e.getValue()))
              .toList());
    }
  }
}
