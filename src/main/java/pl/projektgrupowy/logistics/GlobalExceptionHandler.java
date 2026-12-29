package pl.projektgrupowy.logistics;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
// Run after HIGHEST_PRECEDENCE module handlers and before Boot's Order(0) ProblemDetailsExceptionHandler.
@Order(-100)
class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // Let Spring Security's ExceptionTranslationFilter emit RFC 9457 401/403 responses.
    @ExceptionHandler({AccessDeniedException.class, AuthenticationException.class})
    void rethrowSecurityException(RuntimeException ex) {
        throw ex;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail handleMethodArgumentNotValid(MethodArgumentNotValidException ex, HttpServletRequest request) {
        logValidationWarning(ex, request);
        List<FieldValidationError> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldValidationError(
                        error.getField(), error.getDefaultMessage() != null ? error.getDefaultMessage() : "Invalid"))
                .toList();
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Request validation failed");
        problem.setTitle("Validation Error");
        problem.setProperty("code", "VALIDATION_ERROR");
        problem.setProperty("errors", errors);
        return problem;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail handleUnreadableMessage(HttpMessageNotReadableException ex, HttpServletRequest request) {
        logValidationWarning(ex, request);
        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Malformed JSON request payload");
        problem.setTitle("Malformed Request");
        problem.setProperty("code", "MALFORMED_REQUEST");
        return problem;
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        logValidationWarning(ex, request);
        String parameterName = ex.getName() != null ? ex.getName() : "unknown";
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Invalid value for parameter '" + parameterName + "'");
        problem.setTitle("Invalid Parameter");
        problem.setProperty("code", "INVALID_PARAMETER");
        problem.setProperty("errors", List.of(new FieldValidationError(parameterName, "Invalid parameter format")));
        return problem;
    }

    @ExceptionHandler(ErrorResponseException.class)
    ProblemDetail handleErrorResponse(ErrorResponseException ex, HttpServletRequest request) {
        return handleHttpError(ex.getStatusCode(), ex, request);
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnhandledException(Exception ex, HttpServletRequest request) {
        if (ex instanceof ErrorResponse errorResponse) {
            return handleHttpError(errorResponse.getStatusCode(), ex, request);
        }
        return internalServerError(ex, request);
    }

    private ProblemDetail handleHttpError(HttpStatusCode statusCode, Exception ex, HttpServletRequest request) {
        if (statusCode.is5xxServerError()) {
            return internalServerError(ex, request);
        }
        HttpStatus resolved = HttpStatus.resolve(statusCode.value());
        String reason = resolved != null ? resolved.getReasonPhrase() : "Request Error";
        log.warn(
                "event=http_error method={} path={} status={} exceptionType={}",
                sanitize(request.getMethod()),
                sanitize(request.getRequestURI()),
                statusCode.value(),
                ex.getClass().getSimpleName());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(statusCode, reason);
        problem.setTitle(reason);
        return problem;
    }

    private ProblemDetail internalServerError(Exception ex, HttpServletRequest request) {
        log.error(
                "event=unhandled_exception method={} path={} status=500 exceptionType={}",
                sanitize(request.getMethod()),
                sanitize(request.getRequestURI()),
                ex.getClass().getSimpleName(),
                ex);
        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred");
        problem.setTitle("Internal Server Error");
        problem.setProperty("code", "INTERNAL_ERROR");
        return problem;
    }

    private void logValidationWarning(Exception ex, HttpServletRequest request) {
        log.warn(
                "event=request_validation_failed method={} path={} status=400 exceptionType={}",
                sanitize(request.getMethod()),
                sanitize(request.getRequestURI()),
                ex.getClass().getSimpleName());
    }

    private static String sanitize(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('\r', '_').replace('\n', '_').replace('\t', '_');
    }

    private record FieldValidationError(String field, String message) {}
}
