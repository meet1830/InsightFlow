package com.meetmehta.insightflow.platform.internal;

import org.slf4j.MDC;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
final class ApiErrors extends ResponseEntityExceptionHandler {
  @ExceptionHandler({
    org.springframework.dao.DataAccessException.class,
    org.springframework.transaction.TransactionException.class
  })
  ResponseEntity<Object> unavailable(WebRequest request) {
    return createResponseEntity(null, new HttpHeaders(), HttpStatus.SERVICE_UNAVAILABLE, request);
  }

  @Override
  protected ResponseEntity<Object> createResponseEntity(
      Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    HttpStatus known = HttpStatus.resolve(status.value());
    var problem =
        ProblemDetail.forStatusAndDetail(
            status,
            status.value() == 404 ? "Resource not found." : "Request could not be completed.");
    problem.setProperty("errorCode", known == null ? "HTTP_" + status.value() : known.name());
    problem.setProperty("requestId", MDC.get("requestId"));
    return new ResponseEntity<>(problem, headers, status);
  }
}
