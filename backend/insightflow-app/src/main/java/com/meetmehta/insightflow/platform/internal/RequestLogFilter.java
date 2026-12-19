package com.meetmehta.insightflow.platform.internal;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.*;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

@org.springframework.core.annotation.Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE + 40)
@Component
final class RequestLogFilter extends OncePerRequestFilter {
  static final String HEADER = "X-Request-Id";
  private static final Logger LOG = LoggerFactory.getLogger(RequestLogFilter.class);

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String id = UUID.randomUUID().toString();
    response.setHeader(HEADER, id);
    long start = System.nanoTime();
    try (var ignored = MDC.putCloseable("requestId", id)) {
      try {
        chain.doFilter(request, response);
      } finally {
        Object route = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        LOG.atInfo()
            .addKeyValue("method", request.getMethod())
            .addKeyValue("route", route == null ? "unmapped" : route.toString())
            .addKeyValue("status", response.getStatus())
            .addKeyValue("durationMs", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start))
            .log("HTTP request");
      }
    }
  }
}
