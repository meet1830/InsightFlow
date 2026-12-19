package com.meetmehta.insightflow.platform.internal;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

// Session reads and writes happen outside MVC. Reuse its safe 503 response.
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 41)
final class SessionFailureFilter extends OncePerRequestFilter {
  private final HandlerExceptionResolver errors;

  SessionFailureFilter(@Qualifier("handlerExceptionResolver") HandlerExceptionResolver errors) {
    this.errors = errors;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    try {
      chain.doFilter(request, response);
    } catch (DataAccessException failure) {
      if (response.isCommitted()) throw failure;
      response.resetBuffer();
      if (errors.resolveException(request, response, null, failure) == null) throw failure;
    }
  }
}
