package com.example.elibrary.common.web;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.example.elibrary.common.error.ErrorCode;
import com.example.elibrary.common.error.LibraryException;

/**
 * Single exit point for every failure the HTTP API can produce.
 *
 * <p>Responses use {@link ProblemDetail} (RFC 9457) so the error shape is identical across all
 * endpoints. The {@code code} and {@code timestamp} extension properties are flattened into the
 * top-level JSON object by the framework's {@code ProblemDetailJacksonMixin}.
 *
 * <p>The mapping from {@link ErrorCode} to status lives here and only here: the domain raises a
 * code, the web layer decides what that means over HTTP.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final String INTERNAL_ERROR_CODE = "INTERNAL_ERROR";
    private static final String INTERNAL_ERROR_DETAIL = "An unexpected error occurred";

    private final Clock clock;

    public GlobalExceptionHandler(Clock clock) {
        this.clock = clock;
    }

    @ExceptionHandler(LibraryException.class)
    public ProblemDetail handleLibraryException(LibraryException ex, HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(statusOf(ex.code()), ex.getMessage());
        problem.setProperty("code", ex.code().name());
        decorate(problem, request);
        return problem;
    }

    /**
     * Covers a path segment or query parameter that cannot be converted to the declared type, e.g.
     * {@code /api/v1/books/not-a-uuid} or {@code ?page=abc}. Without this mapping such a request
     * would fall through to the generic handler and be reported as a server fault, which is both a
     * wrong status and a misleading one.
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException ex,
                                            HttpServletRequest request) {
        List<FieldViolation> errors = List.of(new FieldViolation(ex.getName(), "invalid value"));
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                ErrorCode.VALIDATION_FAILED.defaultMessage());
        problem.setProperty("code", ErrorCode.VALIDATION_FAILED.name());
        problem.setProperty("errors", errors);
        decorate(problem, request);
        return problem;
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpectedException(Exception ex, HttpServletRequest request) {
        // The stack trace goes to the log only; the client never sees internal detail.
        log.error("Unhandled exception on {}", request.getRequestURI(), ex);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                INTERNAL_ERROR_DETAIL);
        problem.setProperty("code", INTERNAL_ERROR_CODE);
        decorate(problem, request);
        return problem;
    }

    /**
     * Exhaustive on purpose: a new {@link ErrorCode} without a mapping fails compilation, which is
     * the whole reason this is a switch and not a lookup table. Do not add a {@code default} branch.
     */
    private HttpStatus statusOf(ErrorCode code) {
        return switch (code) {
            case BOOK_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case LOAN_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case BOOK_NOT_AVAILABLE -> HttpStatus.CONFLICT;
            case LOAN_LIMIT_REACHED -> HttpStatus.CONFLICT;
            case DUPLICATE_ACTIVE_LOAN -> HttpStatus.CONFLICT;
            case LOAN_ALREADY_RETURNED -> HttpStatus.CONFLICT;
            case LOAN_NOT_OWNED -> HttpStatus.FORBIDDEN;
            case INVALID_MEMBER_ID -> HttpStatus.BAD_REQUEST;
            case VALIDATION_FAILED -> HttpStatus.BAD_REQUEST;
        };
    }

    private void decorate(ProblemDetail problem, HttpServletRequest request) {
        problem.setProperty("timestamp", Instant.now(clock));
        problem.setInstance(URI.create(request.getRequestURI()));
    }

    private record FieldViolation(String field, String message) {
    }
}
