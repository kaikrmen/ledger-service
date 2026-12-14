package io.github.kaikrmen.ledger.api;

import io.github.kaikrmen.ledger.core.LedgerException;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Every error leaves as an RFC 9457 problem. The type links to docs/problems.md. */
@RestControllerAdvice
class ProblemHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ProblemHandler.class);
    private static final String CATALOG = "https://github.com/kaikrmen/ledger-service/blob/main/docs/problems.md#";

    @ExceptionHandler
    ProblemDetail refused(LedgerException refusal) {
        HttpStatus status = switch (refusal.reason()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case DUPLICATE_ACCOUNT, IDEMPOTENCY_KEY_REUSED, ALREADY_REVERSED -> HttpStatus.CONFLICT;
            case UNBALANCED, CURRENCY_MISMATCH, INSUFFICIENT_FUNDS, BALANCE_OUT_OF_RANGE, NOT_REVERSIBLE ->
                HttpStatus.UNPROCESSABLE_CONTENT;
        };
        String slug = refusal.reason().name().toLowerCase(Locale.ROOT).replace('_', '-');
        return problem(status, slug, refusal.getMessage());
    }

    @ExceptionHandler
    ResponseEntity<ProblemDetail> anonymous(AuthenticationException failure) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .body(problem(HttpStatus.UNAUTHORIZED, "unauthorized", "Send a valid key as a bearer token."));
    }

    @ExceptionHandler
    ProblemDetail denied(AccessDeniedException failure) {
        return problem(HttpStatus.FORBIDDEN, "forbidden", "This key does not allow this action.");
    }

    @ExceptionHandler
    ProblemDetail unexpected(Exception failure) {
        log.error("Unexpected failure", failure);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "internal", "Something went wrong on our side.");
    }

    /** Names each field that is wrong, which the default answer leaves out. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException invalid, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<Map<String, String>> fields = invalid.getBindingResult().getFieldErrors().stream()
                .map(error -> Map.of("field", error.getField(), "message", "" + error.getDefaultMessage()))
                .toList();
        ProblemDetail problem =
                problem(HttpStatus.BAD_REQUEST, "invalid-request", "Some fields of the request are not valid.");
        problem.setProperty("errors", fields);
        return ResponseEntity.badRequest().body(problem);
    }

    private static ProblemDetail problem(HttpStatus status, String slug, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create(CATALOG + slug));
        return problem;
    }
}
