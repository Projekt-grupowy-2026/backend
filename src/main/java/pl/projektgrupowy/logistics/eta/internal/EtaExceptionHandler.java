package pl.projektgrupowy.logistics.eta.internal;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.HandlerMapping;

@RestControllerAdvice(basePackageClasses = TripEtaController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class EtaExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(EtaExceptionHandler.class);

    @ExceptionHandler(EtaTripNotFoundException.class)
    ProblemDetail handleTripNotFound(EtaTripNotFoundException ex, HttpServletRequest request) {
        logDomainWarning(request, HttpStatus.NOT_FOUND, "TRIP_NOT_FOUND");
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Trip Not Found");
        problem.setProperty("code", "TRIP_NOT_FOUND");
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
