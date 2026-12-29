package pl.projektgrupowy.logistics.tracking.internal;

import java.util.List;
import java.util.Map;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(basePackageClasses = TripLifecycleController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class TrackingExceptionHandler {

    @ExceptionHandler(TripExecutionNotFoundException.class)
    ProblemDetail handleNotFound(TripExecutionNotFoundException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Trip Not Found");
        problem.setProperty("code", "TRIP_NOT_FOUND");
        return problem;
    }

    @ExceptionHandler(TripStepNotFoundException.class)
    ProblemDetail handleStepNotFound(TripStepNotFoundException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setTitle("Trip Step Not Found");
        problem.setProperty("code", "TRIP_STEP_NOT_FOUND");
        return problem;
    }

    @ExceptionHandler(TripExecutionAccessDeniedException.class)
    ProblemDetail handleAccessDenied(TripExecutionAccessDeniedException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, ex.getMessage());
        problem.setTitle("Trip Access Denied");
        problem.setProperty("code", "TRIP_ACCESS_DENIED");
        return problem;
    }

    @ExceptionHandler(TripExecutionConflictException.class)
    ProblemDetail handleConflict(TripExecutionConflictException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
        problem.setTitle("Trip Conflict");
        problem.setProperty("code", "TRIP_CONFLICT");
        return problem;
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Invalid value for parameter '" + ex.getName() + "'");
        problem.setTitle("Invalid Parameter");
        problem.setProperty("code", "INVALID_PARAMETER");
        problem.setProperty("errors", List.of(Map.of("field", ex.getName(), "message", "Invalid parameter format")));
        return problem;
    }
}
