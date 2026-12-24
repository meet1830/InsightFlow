package com.meetmehta.insightflow.validation.api;

import static com.meetmehta.insightflow.validation.api.SqlText.*;
import static com.meetmehta.insightflow.validation.api.SqlValidator.Rejection.*;

import com.meetmehta.insightflow.analytics.api.SchemaDiscovery.Name;
import com.meetmehta.insightflow.analytics.api.SchemaDiscovery.Table;
import com.meetmehta.insightflow.generation.api.Parameter;
import java.util.*;
import net.sf.jsqlparser.expression.*;
import net.sf.jsqlparser.expression.operators.relational.*;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.statement.select.*;

/** Safety policy only. PostgreSQL resolves columns, aliases, signatures and grouping. */
final class QueryCheck {
  private static final Set<String> ZONES = java.time.ZoneId.getAvailableZoneIds();
  private static final Set<String> FUNCTIONS =
      Set.of(
          "count",
          "sum",
          "min",
          "max",
          "avg",
          "percentile_cont",
          "percentile_disc",
          "rank",
          "dense_rank",
          "row_number",
          "lag",
          "lead",
          "first_value",
          "last_value",
          "coalesce",
          "nullif",
          "greatest",
          "least",
          "upper",
          "lower",
          "length",
          "trim",
          "concat",
          "substring",
          "replace",
          "abs",
          "ceil",
          "floor",
          "round",
          "date_trunc",
          "to_char",
          "timezone",
          "rollup",
          "cube",
          "grouping");
  private static final Set<String> CASTS =
      Set.of(
          "integer",
          "smallint",
          "bigint",
          "int",
          "numeric",
          "decimal",
          "real",
          "text",
          "varchar",
          "boolean",
          "date",
          "timestamptz",
          "timestamp");
  private static final Set<String> COMPARISONS = Set.of("=", "<>", "!=", "<", ">", "<=", ">=");
  private static final Set<String> OPERATORS =
      Set.of("AND", "OR", "LIKE", "ILIKE", "+", "-", "*", "/", "%");
  private final Set<Name> tables = new HashSet<>();
  private final List<Parameter> parameters;
  private final Set<Integer> bindings = new HashSet<>();
  // Only unqualified references to previously checked CTEs may bypass catalog lookup.
  private final Set<String> ctes = new HashSet<>();

  QueryCheck(List<Table> catalog, List<Parameter> parameters) {
    for (var table : catalog) tables.add(table.name());
    this.parameters = parameters;
  }

  // Synthetic observations only. Never infer aggregate status from aliases or JDBC types.
  static boolean summaryProjection(Select select, List<Table> catalog) {
    if (!(select instanceof PlainSelect plain)) return false;
    boolean aggregate = false;
    for (var item : plain.getSelectItems()) {
      if (!(item.getExpression() instanceof Function function)) return false;
      switch (function.getName().toLowerCase(Locale.ROOT)) {
        case "date_trunc" -> {}
        case "count" -> aggregate = true;
        case "sum", "avg" -> {
          var args = function.getParameters();
          if (args == null || args.size() != 1 || !(args.get(0) instanceof Column column))
            return false;
          String field = name(column.getColumnName());
          if (field.toLowerCase(Locale.ROOT).matches("(.*_)?(id|key|code|phone|zip)")
              || catalog.stream()
                  .anyMatch(
                      table ->
                          table.keys().stream().anyMatch(key -> key.columns().contains(field))
                              || table.foreignKeys().stream()
                                  .anyMatch(
                                      key ->
                                          key.columns().stream()
                                              .anyMatch(pair -> pair.source().equals(field)))))
            return false;
          aggregate = true;
        }
        default -> {
          return false;
        }
      }
    }
    return aggregate;
  }

  void check(Select select) {
    read(select);
    if (bindings.size() != parameters.size()) throw new Denied(PARAMETER_MISMATCH);
  }

  private void read(Select select) {
    require(
        select.getForMode() == null
            && select.getForClause() == null
            && select.getForUpdate() == null
            && select.getFetch() == null
            && select.getLimitBy() == null
            && select.getIsolation() == null);
    var local = new HashSet<String>();
    if (select.getWithItemsList() != null)
      for (var item : select.getWithItemsList()) {
        require(
            !item.isRecursive()
                && item.getStatement() instanceof ParenthesedSelect
                && item.getSearchClause() == null
                && item.getCycleClause() == null);
        read((ParenthesedSelect) item.getStatement());
        String label = name(item.getAliasName());
        require(ctes.add(label));
        local.add(label);
      }
    switch (select) {
      case PlainSelect plain -> plain(plain);
      case SetOperationList set -> set.getSelects().forEach(this::read);
      case ParenthesedSelect nested -> read(nested.getSelect());
      default -> throw new Denied(UNSUPPORTED_OPERATION);
    }
    order(select.getOrderByElements());
    if (select.getLimit() != null) {
      require(select.getLimit().getOffset() == null);
      bound(select.getLimit().getRowCount(), 1);
    }
    if (select.getOffset() != null) bound(select.getOffset().getOffset(), 0);
    ctes.removeAll(local);
  }

  private void plain(PlainSelect p) {
    require(
        p.getIntoTables() == null
            && p.getIntoTempTable() == null
            && p.getWindowDefinitions() == null
            && p.getQualify() == null
            && p.getTop() == null
            && p.getSampleClause() == null
            && p.getLateralViews() == null);
    if (p.getFromItem() != null) source(p.getFromItem());
    if (p.getJoins() != null)
      for (var join : p.getJoins()) {
        source(join.getFromItem());
        require(!join.isNatural() && !join.isSimple() && !join.isApply());
        join.getOnExpressions().forEach(this::expression);
        expressions(join.getUsingColumns());
      }
    if (p.getDistinct() != null && p.getDistinct().getOnSelectItems() != null)
      p.getDistinct().getOnSelectItems().forEach(i -> expression(i.getExpression()));
    for (var item : p.getSelectItems()) {
      if (item.getExpression() instanceof JdbcParameter) throw new Denied(PARAMETER_MISMATCH);
      expression(item.getExpression());
    }
    expression(p.getWhere());
    // A structural zero guard excludes empty denominators. Check the entire aggregate
    // normally and keep other thresholds and all ordinary filters parameterized.
    if (p.getHaving() instanceof GreaterThan guard
        && guard.getLeftExpression() instanceof Function aggregate
        && Set.of("sum", "count").contains(name(aggregate.getName()))
        && guard.getRightExpression() instanceof LongValue value
        && value.toString().equals("0")) {
      function(aggregate);
    } else expression(p.getHaving());
    if (p.getGroupBy() != null) {
      expressions(p.getGroupBy().getGroupByExpressionList());
      expressions(p.getGroupBy().getGroupingSets());
    }
  }

  private void source(FromItem item) {
    require(item.getPivot() == null && item.getUnPivot() == null);
    if (item instanceof ParenthesedSelect nested) {
      read(nested);
      return;
    }
    if (!(item instanceof net.sf.jsqlparser.schema.Table table))
      throw new Denied(UNSUPPORTED_OPERATION);
    require(table.getSampleClause() == null && table.getNameParts().size() <= 2);
    String relation = name(table.getName());
    boolean allowed =
        table.getSchemaName() == null
            ? ctes.contains(relation)
            : tables.contains(new Name(name(table.getSchemaName()), relation));
    if (!allowed) throw new Denied(UNKNOWN_OBJECT);
  }

  private Parameter binding(JdbcParameter p) {
    Integer index = p.getIndex();
    if (p.isUseFixedIndex()
        || index == null
        || index < 1
        || index > parameters.size()
        || !bindings.add(index)) throw new Denied(PARAMETER_MISMATCH);
    return parameters.get(index - 1);
  }

  private void bound(Expression e, long minimum) {
    if (!(e instanceof JdbcParameter p)
        || !(binding(p).value() instanceof Long count)
        || count < minimum) throw new Denied(PARAMETER_MISMATCH);
  }

  private void order(List<OrderByElement> elements) {
    if (elements != null) for (var element : elements) expression(element.getExpression());
  }

  private void expressions(Collection<? extends Expression> list) {
    if (list != null) list.forEach(this::expression);
  }

  private void expression(Expression e) {
    switch (e) {
      case null -> {}
      case Column c -> {
        require(c.getArrayConstructor() == null);
        // PostgreSQL also resolves hidden system columns outside the discovered business schema.
        require(
            !Set.of("ctid", "xmin", "xmax", "cmin", "cmax", "tableoid")
                .contains(name(c.getColumnName())));
      }
      // JSqlParser represents bare date-unit aliases such as ORDER BY month this way.
      case DateUnitExpression unit ->
          require(unit.toString().matches("(?i)year|quarter|month|week|day"));
      case LongValue ignored -> {}
      case DoubleValue ignored -> {}
      case NullValue ignored -> {}
      case TimezoneExpression local -> {
        expression(local.getLeftExpression());
        for (var zone : local.getTimezoneExpressions()) {
          if (zone instanceof StringValue literal) require(ZONES.contains(literal.getValue()));
          else if (zone instanceof JdbcParameter parameter) binding(parameter);
          else throw new Denied(UNSUPPORTED_OPERATION);
        }
      }
      case TimeKeyExpression time ->
          require("current_date".equalsIgnoreCase(time.getStringValue()));
      case IntervalExpression interval -> {
        require(
            interval.getParameter() != null
                && interval
                    .getParameter()
                    .matches("(?i)'[0-9]+ (year|month|week|day|hour|minute|second)s?'"));
        expression(interval.getExpression());
      }
      case JdbcParameter p -> binding(p);
      case ParenthesedSelect sub -> read(sub);
      case ExpressionList<?> list -> expressions(list);
      case ExistsExpression exists -> expression(exists.getRightExpression());
      case NotExpression not -> expression(not.getExpression());
      case IsNullExpression test -> expression(test.getLeftExpression());
      case InExpression in -> {
        expression(in.getLeftExpression());
        if (in.getRightExpression() instanceof ExpressionList<?> list) list.forEach(this::filter);
        else expression(in.getRightExpression());
      }
      case Between range -> {
        expression(range.getLeftExpression());
        filter(range.getBetweenExpressionStart());
        filter(range.getBetweenExpressionEnd());
      }
      case CaseExpression choice -> {
        expression(choice.getSwitchExpression());
        for (var branch : choice.getWhenClauses()) {
          expression(branch.getWhenExpression());
          expression(branch.getThenExpression());
        }
        expression(choice.getElseExpression());
      }
      case BinaryExpression binary -> {
        String op = binary.getStringExpression().toUpperCase(Locale.ROOT);
        if (binary instanceof LikeExpression like) require(like.getEscape() == null);
        if (COMPARISONS.contains(op)) {
          filter(binary.getLeftExpression());
          filter(binary.getRightExpression());
        } else {
          require(OPERATORS.contains(op));
          expression(binary.getLeftExpression());
          expression(binary.getRightExpression());
        }
      }
      case CastExpression cast -> {
        require(
            cast.getColDataType() != null
                && CASTS.contains(name(cast.getColDataType().getDataType())));
        expression(cast.getLeftExpression());
      }
      case ExtractExpression extract -> expression(extract.getExpression());
      case Function f -> function(f);
      case AnalyticExpression analytic -> analytic(analytic);
      default -> throw new Denied(UNSUPPORTED_OPERATION);
    }
  }

  // Require data values to be bound even when wrapped in casts or parentheses.
  private void filter(Expression operand) {
    if (operand instanceof LongValue || operand instanceof DoubleValue)
      throw new Denied(PARAMETER_MISMATCH);
    if (operand instanceof ParenthesedExpressionList<?> list && list.size() == 1)
      filter(list.getFirst());
    else if (operand instanceof CastExpression cast) {
      require(
          cast.getColDataType() != null
              && CASTS.contains(name(cast.getColDataType().getDataType())));
      filter(cast.getLeftExpression());
    } else expression(operand);
  }

  private void function(Function f) {
    String fn = name(f.getName());
    require(
        FUNCTIONS.contains(fn)
            && f.getAttribute() == null
            && f.getChainedParameters() == null
            && f.getKeep() == null
            && f.getLimit() == null
            && f.getHavingClause() == null
            && (f.getKeywordArguments() == null || f.getKeywordArguments().isEmpty()));
    order(f.getOrderByElements());
    expressions(f.getNamedParameters());
    var args = f.getParameters();
    if (args == null) return;
    if (fn.equals("to_char")) {
      // Calendar labels only. Keep arbitrary formatting expressions outside this subset.
      require(
          args.size() == 2
              && args.getLast() instanceof StringValue format
              && format.getValue().matches("(?i)YYYY(-MM(-DD)?)?"));
      expression(args.getFirst());
    } else if (fn.equals("timezone")
        && args.size() == 2
        && args.getFirst() instanceof StringValue zone) {
      require(ZONES.contains(zone.getValue()));
      expression(args.getLast());
    } else if (fn.equals("date_trunc")
        && args.size() == 2
        && args.getFirst() instanceof StringValue unit) {
      require(unit.getValue().matches("(?i)year|quarter|month|week|day|hour|minute|second"));
      expression(args.getLast());
    } else for (var arg : args) argument(fn, arg);
  }

  private void argument(String fn, Expression arg) {
    if (fn.equals("count") && arg != null && arg.getClass() == AllColumns.class) return;
    expression(arg);
  }

  private void analytic(AnalyticExpression a) {
    String fn = name(a.getName());
    require(
        FUNCTIONS.contains(fn)
            && a.getWindowName() == null
            && a.getKeep() == null
            && a.getHavingClause() == null
            && a.getLimit() == null
            && (a.getKeywordArguments() == null || a.getKeywordArguments().isEmpty()));
    argument(fn, a.getExpression());
    expression(a.getOffset());
    expression(a.getDefaultValue());
    expression(a.getFilterExpression());
    expressions(a.getPartitionExpressionList());
    order(a.getOrderByElements());
    order(a.getFuncOrderBy());
    var frame = a.getWindowElement();
    if (frame == null) return;
    if (frame.getOffset() != null) expression(frame.getOffset().getExpression());
    if (frame.getRange() != null) {
      expression(frame.getRange().getStart().getExpression());
      expression(frame.getRange().getEnd().getExpression());
    }
  }
}
