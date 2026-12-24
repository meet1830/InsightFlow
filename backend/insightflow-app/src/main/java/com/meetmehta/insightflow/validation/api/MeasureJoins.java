package com.meetmehta.insightflow.validation.api;

import static com.meetmehta.insightflow.validation.api.SqlText.name;

import com.meetmehta.insightflow.analytics.api.SchemaDiscovery.*;
import java.util.*;
import net.sf.jsqlparser.expression.*;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.statement.select.*;

/** Check simple investigation sums and averages for multiplication by independent detail rows. */
final class MeasureJoins {
  private final Map<String, Table> sources = new HashMap<>();
  private final Map<String, Set<String>> parents = new HashMap<>();

  static boolean preservesRows(Select select, List<Table> catalog) {
    if (!(select instanceof PlainSelect plain) || plain.getJoins() == null) return true;
    var graph = new MeasureJoins();
    // Derived tables can have their own grouping. Do not infer foreign keys for them.
    if (!graph.add(plain.getFromItem(), catalog)) return true;
    for (var join : plain.getJoins()) {
      if (!graph.add(join.getFromItem(), catalog)) return true;
      join.getOnExpressions().forEach(graph::connect);
    }
    for (var item : plain.getSelectItems()) {
      if (item.getExpression() instanceof Function f
          && Set.of("sum", "avg").contains(name(f.getName()))
          && f.getParameters() != null
          && f.getParameters().size() == 1
          && f.getParameters().get(0) instanceof Column measure) {
        String source = graph.alias(measure);
        if (source == null || !graph.reachesAll(source)) return false;
      }
    }
    return true;
  }

  private boolean add(FromItem from, List<Table> catalog) {
    if (!(from instanceof net.sf.jsqlparser.schema.Table table) || table.getSchemaName() == null)
      return false;
    var relation = new Name(name(table.getSchemaName()), name(table.getName()));
    for (var entry : catalog)
      if (entry.name().equals(relation)) {
        sources.put(
            table.getAlias() == null ? relation.table() : name(table.getAlias().getName()), entry);
        return true;
      }
    return false;
  }

  private String alias(Column column) {
    if (column.getTable() != null) return name(column.getTable().getName());
    String field = name(column.getColumnName());
    return sources.entrySet().stream()
        .filter(e -> e.getValue().columns().stream().anyMatch(c -> c.name().equals(field)))
        .map(Map.Entry::getKey)
        .findFirst()
        .orElse(null);
  }

  private void connect(Expression predicate) {
    if (predicate instanceof AndExpression and) {
      connect(and.getLeftExpression());
      connect(and.getRightExpression());
    } else if (predicate instanceof EqualsTo eq
        && eq.getLeftExpression() instanceof Column a
        && eq.getRightExpression() instanceof Column b) {
      edge(a, b);
      edge(b, a);
    }
  }

  private void edge(Column child, Column parent) {
    String from = alias(child), to = alias(parent);
    if (!sources.containsKey(from) || !sources.containsKey(to)) return;
    for (var fk : sources.get(from).foreignKeys()) {
      if (fk.target().equals(sources.get(to).name())
          && fk.columns()
              .equals(
                  List.of(
                      new ColumnPair(name(child.getColumnName()), name(parent.getColumnName())))))
        parents.computeIfAbsent(from, k -> new HashSet<>()).add(to);
    }
  }

  private boolean reachesAll(String source) {
    var pending = new ArrayDeque<String>();
    var seen = new HashSet<String>();
    pending.add(source);
    while (!pending.isEmpty()) {
      String next = pending.remove();
      if (seen.add(next)) pending.addAll(parents.getOrDefault(next, Set.of()));
    }
    return seen.containsAll(sources.keySet());
  }
}
