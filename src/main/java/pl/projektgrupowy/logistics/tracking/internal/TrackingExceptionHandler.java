package pl.projektgrupowy.logistics.tracking.internal;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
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
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.HandlerMapping;
import pl.projektgrupowy.logistics.tracking.internal.InvalidLocationException.FieldValidationError;

@RestControllerAdvice(basePackageClasses = TripLifecycleController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class TrackingExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(TrackingExceptionHandler.class);

    @ExceptionHandler(TripExecutionNotFoundException.class)
    ProblemDetail handleNotFound(TripExecutionNotFoundException ex, HttpServletRequest request) {
        logDomainWarning(request, HttpStatus.NOT_FOUND, "TRIP_NOT_FOUND");
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Trip Not Found");
        problem.setProperty("code", "TRIP_NOT_FOUND");
        return problem;
    }

    @ExceptionHandler(TripStepNotFoundException.class)
    ProblemDetail handleStepNotFound(TripStepNotFoundException ex, HttpServletRequest request) {
        logDomainWarning(request, HttpStatus.NOT_FOUND, "TRIP_STEP_NOT_FOUND");
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Trip Step Not Found");
        problem.setProperty("code", "TRIP_STEP_NOT_FOUND");
        return problem;
    }

    @ExceptionHandler(VehicleLocationNotFoundException.class)
    ProblemDetail handleLocationNotFound(VehicleLocationNotFoundException ex, HttpServletRequest request) {
        logDomainWarning(request, HttpStatus.NOT_FOUND, "LOCATION_NOT_FOUND");
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Location Not Found");
        problem.setProperty("code", "LOCATION_NOT_FOUND");
        return problem;
    }

    @ExceptionHandler(TripExecutionAccessDeniedException.class)
    ProblemDetail handleAccessDenied(TripExecutionAccessDeniedException ex, HttpServletRequest request) {
        logDomainWarning(request, HttpStatus.FORBIDDEN, "TRIP_ACCESS_DENIED");
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, ex.getMessage());
        problem.setTitle("Trip Access Denied");
        problem.setProperty("code", "TRIP_ACCESS_DENIED");
        return problem;
    }

    @ExceptionHandler(TripExecutionConflictException.class)
    ProblemDetail handleConflict(TripExecutionConflictException ex, HttpServletRequest request) {
        logDomainWarning(request, HttpStatus.CONFLICT, "TRIP_CONFLICT");
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        problem.setTitle("Trip Conflict");
        problem.setProperty("code", "TRIP_CONFLICT");
        return problem;
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException ex, HttpServletRequest request) {
        logDomainWarning(request, HttpStatus.BAD_REQUEST, "INVALID_PARAMETER", matchedPathOrUri(request));
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Invalid value for parameter '" + ex.getName() + "'");
        problem.setTitle("Invalid Parameter");
        problem.setProperty("code", "INVALID_PARAMETER");
        problem.setProperty("errors", List.of(Map.of("field", ex.getName(), "message", "Invalid parameter format")));
        return problem;
    }

    @ExceptionHandler(InvalidLocationException.class)
    ProblemDetail handleInvalidLocation(InvalidLocationException ex, HttpServletRequest request) {
        return validationProblem(request, ex.getErrors());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail handleMethodArgumentNotValid(MethodArgumentNotValidException ex, HttpServletRequest request) {
        List<FieldValidationError> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldValidationError(
                        error.getField(), error.getDefaultMessage() != null ? error.getDefaultMessage() : "Invalid"))
                .toList();
        return validationProblem(request, errors);
    }

    private static ProblemDetail validationProblem(HttpServletRequest request, List<FieldValidationError> errors) {
        logDomainWarning(request, HttpStatus.BAD_REQUEST, "VALIDATION_ERROR");
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Request validation failed");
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
