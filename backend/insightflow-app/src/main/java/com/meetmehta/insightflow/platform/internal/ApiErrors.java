package com.meetmehta.insightflow.platform.internal;

import com.meetmehta.insightflow.platform.api.ApiProblems;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
final class ApiErrors extends ResponseEntityExceptionHandler {
  @ExceptionHandler(Exception.class)
  ProblemDetail unexpected(Exception failure) throws Exception {
    // Let Spring Security apply the same policy as for filter-level failures.
    if (failure instanceof AccessDeniedException || failure instanceof AuthenticationException) {
      throw failure;
    }
    LoggerFactory.getLogger(ApiErrors.class)
        .error("Unhandled API failure: {}", failure.getClass().getName());
    return ApiProblems.create(HttpStatus.INTERNAL_SERVER_ERROR);
  }

  @Override
  protected ResponseEntity<Object> createResponseEntity(
      Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    return new ResponseEntity<>(ApiProblems.create(status), headers, status);
  }
}
