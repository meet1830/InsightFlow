package com.meetmehta.insightflow.validation.api;

import static com.meetmehta.insightflow.validation.api.SqlValidator.Rejection.*;

import com.meetmehta.insightflow.generation.api.Parameter;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

final class SqlText {
  static final class Denied extends RuntimeException {
    final SqlValidator.Rejection reason;

    Denied(SqlValidator.Rejection reason) {
      super(null, null, false, false);
      this.reason = reason;
    }
  }

  static void require(boolean condition) {
    if (!condition) throw new Denied(UNSUPPORTED_OPERATION);
  }

  private static final Pattern WORD = Pattern.compile("[a-zA-Z_][a-zA-Z_0-9]*");
  private static final Pattern TOKEN =
      Pattern.compile(
          "\\s+|[a-zA-Z_][a-zA-Z_0-9]*|[0-9]+(?:\\.[0-9]+)?|\"[^\"\\p{Cntrl}]+\"|'[a-zA-Z_0-9 /+-]+'|<>|!=|<=|>=|::|[().,?+*/%=<>-]");

  // A bounded lexical guard and a completeness check, never the source of executable SQL.
  static List<String> tokens(String sql) {
    require(sql.length() <= 16384 && !sql.contains("--") && !sql.contains("/*"));
    var matcher = TOKEN.matcher(sql);
    var result = new ArrayList<String>();
    int depth = 0;
    int end = 0;
    while (matcher.find()) {
      require(matcher.start() == end);
      end = matcher.end();
      String token = matcher.group();
      if (token.isBlank()) continue;
      if (token.equals("(")) require(++depth <= 24);
      if (token.equals(")")) require(--depth >= 0);
      require(result.size() < 1024);
      result.add(
          token.startsWith("\"") || token.startsWith("'") ? token : token.toLowerCase(Locale.ROOT));
    }
    require(end == sql.length() && depth == 0);
    return result;
  }

  record Input(String sql, List<Parameter> parameters) {}

  // Bind bare integer BETWEEN endpoints, preserving the position of every original ?.
  // The lexer keeps quoted text intact. The resulting SQL still passes every validation stage.
  static Input bindRanges(String sql, List<Parameter> parameters) {
    var words = tokens(sql);
    if (!words.contains("between")) return new Input(sql, parameters);
    var ordered = new ArrayList<Parameter>();
    var original = parameters.iterator();
    var matcher = TOKEN.matcher(sql);
    var output = new StringBuilder();
    int index = -1;
    while (matcher.find()) {
      if (matcher.group().isBlank()) continue;
      String word = words.get(++index);
      if (word.equals("?")) {
        if (!original.hasNext()) throw new Denied(PARAMETER_MISMATCH);
        ordered.add(original.next());
      } else if (word.matches("[0-9]+") && isRangeEndpoint(words, index)) {
        ordered.add(new Parameter(Parameter.Type.INTEGER, Long.parseLong(word)));
        matcher.appendReplacement(output, "?");
      }
    }
    if (original.hasNext()) throw new Denied(PARAMETER_MISMATCH);
    return new Input(matcher.appendTail(output).toString(), ordered);
  }

  private static boolean isRangeEndpoint(List<String> words, int index) {
    int start = index > 0 && words.get(index - 1).equals("between") ? index - 1 : index - 3;
    return start >= 0
        && start + 3 < words.size()
        && words.get(start).equals("between")
        && words.get(start + 1).matches("[0-9]+|[?]")
        && words.get(start + 2).equals("and")
        && words.get(start + 3).matches("[0-9]+|[?]");
  }

  static String name(String raw) {
    if (raw == null) throw new Denied(UNKNOWN_OBJECT);
    if (raw.startsWith("\"") && raw.endsWith("\"") && raw.length() > 2) {
      String value = raw.substring(1, raw.length() - 1);
      require(!value.contains("\"") && value.getBytes(StandardCharsets.UTF_8).length <= 63);
      return value;
    }
    require(WORD.matcher(raw).matches() && raw.length() <= 63);
    return raw.toLowerCase(Locale.ROOT);
  }
}
