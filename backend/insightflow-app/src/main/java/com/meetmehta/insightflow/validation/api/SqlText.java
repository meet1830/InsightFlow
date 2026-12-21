package com.meetmehta.insightflow.validation.api;

import static com.meetmehta.insightflow.validation.api.SqlValidator.Rejection.*;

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
          "\\s+|[a-zA-Z_][a-zA-Z_0-9]*|[0-9]+(?:\\.[0-9]+)?|\"[^\"\\p{Cntrl}]+\"|'[a-zA-Z_0-9 ]+'|<>|!=|<=|>=|::|[().,?+*/%=<>-]");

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
