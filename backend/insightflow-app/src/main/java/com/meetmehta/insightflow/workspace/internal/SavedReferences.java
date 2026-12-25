package com.meetmehta.insightflow.workspace.internal;

import com.meetmehta.insightflow.workspace.internal.QuestionService.Answer;
import java.util.*;
import java.util.regex.Pattern;

// Positions are one-based in both the table and F020 evidence links.
final class SavedReferences {
  private static final List<String> ORDINALS =
      List.of(
          "first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth",
          "tenth");
  static final String NEED_CHECK = "Which check do you mean? Reply with the check number.";
  private static final String ORDINAL =
      "(?:" + String.join("|", ORDINALS) + "|[0-9]{1,6}(?:st|nd|rd|th))";
  private static final String NUMBER = "(?:" + ORDINAL + "|[0-9]{1,6})";
  private static final String JOIN = "(?:\\s*,\\s*|\\s+and\\s+)";

  // "top 5 products" is a limit. Only ordinals can precede a noun.
  private static List<Integer> positions(String text, String noun) {
    var matcher =
        Pattern.compile(
                "\\b(?:"
                    + noun
                    + ")\\s*#?("
                    + NUMBER
                    + "(?:"
                    + JOIN
                    + NUMBER
                    + "){0,20})\\b|\\b("
                    + ORDINAL
                    + "(?:"
                    + JOIN
                    + ORDINAL
                    + "){0,20})\\s+(?:"
                    + noun
                    + ")\\b")
            .matcher(text);
    var numbers = new ArrayList<Integer>();
    while (matcher.find()) {
      String group = matcher.group(1) == null ? matcher.group(2) : matcher.group(1);
      for (String n : group.split(JOIN))
        numbers.add(
            ORDINALS.contains(n)
                ? ORDINALS.indexOf(n) + 1
                : Integer.parseInt(n.replaceAll("[a-z]", "")));
    }
    return numbers;
  }

  static String select(
      String request, List<Answer> tables, Map<String, Object> input, boolean synthetic) {
    String text = request.toLowerCase(Locale.ROOT);
    var checks = positions(text, "check|table");
    if (checks.stream().distinct().count() > 1) return "Which single check should I use?";
    var rows =
        positions(
            text,
            "rows?|products?|items?|chart points?|points?|bars?|results?|orders?|stores?|regions?|customers?");
    boolean line = !positions(text, "(?:chart )?points?").isEmpty();
    boolean bar = !positions(text, "bars?").isEmpty();
    var columns = positions(text, "columns?");
    boolean sql = text.matches("(?s).*\\b(sql|query|parameters?)\\b.*");
    var findings = positions(text, "findings?");
    var investigation = tables.getFirst().investigation();
    if (!findings.isEmpty() || text.contains("hypothesis") || text.contains("limitation")) {
      if (investigation == null || investigation.findings() == null || !synthetic)
        return "Which saved finding do you mean?";
      var f = investigation.findings();
      if (findings.stream().anyMatch(i -> i < 1 || i > f.measured().size()))
        return "Which available finding should I use?";
      input.put(
          "selectedFindings",
          new Findings(
              findings.stream().map(i -> f.measured().get(i - 1)).toList(),
              f.hypothesis(),
              f.limitations()));
    }
    if (rows.isEmpty() && columns.isEmpty() && checks.isEmpty() && !sql && !text.contains("chart"))
      return null;
    if (tables.size() > 1 && checks.isEmpty()) return NEED_CHECK;
    int check = checks.isEmpty() ? 1 : checks.getLast();
    if (check < 1 || check > tables.size()) return "Which available check should I use?";
    var table = tables.get(check - 1);
    if (table.rows() == null) return "Which result table do you mean?";
    if ((line || bar)
        && (table.chart() == null
            || !table
                .chart()
                .types()
                .contains(line ? ChartAnalyzer.Type.LINE : ChartAnalyzer.Type.BAR)))
      return "Which visible chart or table row should I use?";
    if (table.chart() != null) input.put("chart", table.chart());
    if (table.assumptions() != null) input.put("assumptions", table.assumptions());
    if (table.clarificationPoints() != null) input.put("alternatives", table.clarificationPoints());
    input.put("check", check);
    input.put("columns", table.columns());
    if (table.check() != null) input.put("purpose", table.check().purpose());
    if (sql && synthetic) {
      input.put("savedSql", table.sql());
      input.put("bindings", table.parameters());
    }
    if (columns.stream().anyMatch(i -> i < 1 || i > table.columns().size()))
      return "Which available column do you mean?";
    if (!columns.isEmpty()) input.put("selectedColumns", columns);
    if (rows.isEmpty()) return null;
    if (!synthetic)
      return "Please name the item. Saved row values cannot be shared for this source.";
    var pages = positions(text, "page");
    int offset = pages.isEmpty() ? 0 : (pages.getLast() - 1) * 50;
    var selected = new LinkedHashMap<Integer, List<String>>();
    if (!pages.isEmpty() && (pages.getLast() < 1 || pages.size() > 1))
      return "Which single page should I use?";
    for (int row : rows) {
      int index =
          line && table.chart().reverseLine() ? table.rows().size() + 1 - row : offset + row;
      if (row < 1 || index < 1 || index > table.rows().size() || (!pages.isEmpty() && row > 50))
        return "That row is outside the saved result. Which available row do you mean?";
      selected.put(index, table.rows().get(index - 1));
    }
    input.put("selectedRows", selected);
    input.put("truncated", table.truncated());
    return null;
  }
}
