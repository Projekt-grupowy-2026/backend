package pl.projektgrupowy.logistics.planning.internal;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.HandlerMapping;
import pl.projektgrupowy.logistics.planning.internal.InvalidRoutePlanException.FieldValidationError;

@RestControllerAdvice(basePackageClasses = RoutePlanController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class PlanningExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(PlanningExceptionHandler.class);

    @ExceptionHandler(InvalidRoutePlanException.class)
    ProblemDetail handleInvalidRoutePlan(InvalidRoutePlanException ex, HttpServletRequest request) {
        logDomainWarning(request, HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_ROUTE_PLAN");
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, ex.getMessage());
        problem.setTitle("Invalid Route Plan");
        problem.setProperty("code", "INVALID_ROUTE_PLAN");
        problem.setProperty("errors", ex.getErrors());
        return problem;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail handleMethodArgumentNotValid(MethodArgumentNotValidException ex, HttpServletRequest request) {
        logDomainWarning(request, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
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

    @ExceptionHandler(HandlerMethodValidationException.class)
    ProblemDetail handleHandlerMethodValidation(HandlerMethodValidationException ex, HttpServletRequest request) {
        logDomainWarning(request, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        List<FieldValidationError> errors = ex.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> new FieldValidationError(
                                result.getMethodParameter().getParameterName(),
                                error.getDefaultMessage() != null ? error.getDefaultMessage() : "Invalid")))
                .toList();
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Parameter validation failed");
        problem.setTitle("Validation Error");
        problem.setProperty("code", "VALIDATION_ERROR");
        problem.setProperty("errors", errors);
        return problem;
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ProblemDetail handleConstraintViolation(ConstraintViolationException ex, HttpServletRequest request) {
        logDomainWarning(request, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        List<FieldValidationError> errors = ex.getConstraintViolations().stream()
                .map(v -> new FieldValidationError(v.getPropertyPath().toString(), v.getMessage()))
                .toList();
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Parameter validation failed");
        problem.setTitle("Validation Error");
        problem.setProperty("code", "VALIDATION_ERROR");
        problem.setProperty("errors", errors);
        return problem;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail handleUnreadableMessage(HttpMessageNotReadableException ex, HttpServletRequest request) {
        logDomainWarning(request, HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST");
        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Malformed JSON request payload");
        problem.setTitle("Malformed Request");
        problem.setProperty("code", "MALFORMED_REQUEST");
        return problem;
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        logDomainWarning(request, HttpStatus.BAD_REQUEST, "INVALID_PARAMETER", matchedPathOrUri(request));
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Invalid value for parameter '" + ex.getName() + "'");
        problem.setTitle("Invalid Parameter");
        problem.setProperty("code", "INVALID_PARAMETER");
        problem.setProperty("errors", List.of(new FieldValidationError(ex.getName(), "Invalid parameter format")));
        return problem;
    }

    @ExceptionHandler(RoutePlanNotFoundException.class)
    ProblemDetail handleNotFound(RoutePlanNotFoundException ex, HttpServletRequest request) {
        logDomainWarning(request, HttpStatus.NOT_FOUND, "ROUTE_PLAN_NOT_FOUND");
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Route Plan Not Found");
        problem.setProperty("code", "ROUTE_PLAN_NOT_FOUND");
        return problem;
    }

    @ExceptionHandler(RoutePlanConflictException.class)
    ProblemDetail handleConflict(RoutePlanConflictException ex, HttpServletRequest request) {
        logDomainWarning(request, HttpStatus.CONFLICT, "ROUTE_PLAN_CONFLICT");
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        problem.setTitle("Route Plan Conflict");
        problem.setProperty("code", "ROUTE_PLAN_CONFLICT");
        return problem;
    }

    @ExceptionHandler(DriverNotFoundException.class)
    ProblemDetail handleDriverNotFound(DriverNotFoundException ex, HttpServletRequest request) {
        logDomainWarning(request, HttpStatus.NOT_FOUND, "DRIVER_NOT_FOUND");
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Driver Not Found");
        problem.setProperty("code", "DRIVER_NOT_FOUND");
        return problem;
    }

    private static void logDomainWarning(HttpServletRequest request, HttpStatus status, String code) {
        logDomainWarning(request, status, code, request.getRequestURI());
    }

    private static void logDomainWarning(HttpServletRequest request, HttpStatus status, String code, String rawPath) {
        log.warn(
                "event=domain_error method={} path={} status={} code={}",
                sanitize(request.getMethod()),
                sanitize(rawPath),
                status.value(),
                code);
    }

    private static String matchedPathOrUri(HttpServletRequest request) {
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return pattern instanceof String matched ? matched : request.getRequestURI();
    }

    private static String sanitize(String value) {
        if (value == null) {
            return "";
        }
        return value.replaceAll("[\\p{Cntrl}\\u0085\\u2028\\u2029]", "_");
    }
}
