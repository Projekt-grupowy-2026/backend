package pl.projektgrupowy.logistics.planning.internal;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.core.MethodParameter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.HandlerMapping;

class PlanningExceptionHandlerTest {

    private final PlanningExceptionHandler handler = new PlanningExceptionHandler();
    private Logger handlerLogger;
    private ListAppender<ILoggingEvent> logAppender;

    @BeforeEach
    void attachLogAppender() {
        handlerLogger = (Logger) LoggerFactory.getLogger(PlanningExceptionHandler.class);
        logAppender = new ListAppender<>();
        logAppender.start();
        handlerLogger.addAppender(logAppender);
    }

    @AfterEach
    void detachLogAppender() {
        if (handlerLogger != null && logAppender != null) {
            handlerLogger.detachAppender(logAppender);
            logAppender.stop();
        }
    }

    @Test
    void shouldLogStructuredWarnWithoutExceptionMessage_whenRoutePlanIsInvalid() {
        // given
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/routes\r\n\t\u2028check");
        request.setQueryString("token=secret-query");
        InvalidRoutePlanException ex = new InvalidRoutePlanException(
                "secret-lat=54.352-lon=18.6466",
                List.of(new InvalidRoutePlanException.FieldValidationError("points", "invalid")));

        // when
        var problem = handler.handleInvalidRoutePlan(ex, request);

        // then
        assertThat(problem.getStatus()).isEqualTo(422);
        assertThat(logAppender.list).hasSize(1);
        ILoggingEvent event = logAppender.list.getFirst();
        assertThat(event.getLevel()).isEqualTo(Level.WARN);
        assertThat(event.getThrowableProxy()).isNull();
        assertThat(event.getFormattedMessage())
                .isEqualTo(
                        "event=domain_error method=POST path=/api/v1/routes____check status=422 code=INVALID_ROUTE_PLAN")
                .doesNotContain("secret-lat")
                .doesNotContain("secret-query");
    }

    @Test
    void shouldLogStructuredWarn_whenRoutePlanNotFound() {
        // given
        UUID routeId = UUID.fromString("8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/routes/" + routeId);
        request.setQueryString("token=secret-query");

        // when
        var problem = handler.handleNotFound(new RoutePlanNotFoundException(routeId), request);

        // then
        assertThat(problem.getStatus()).isEqualTo(404);
        assertThat(logAppender.list).hasSize(1);
        assertThat(logAppender.list.getFirst().getFormattedMessage())
                .isEqualTo("event=domain_error method=GET path=/api/v1/routes/" + routeId
                        + " status=404 code=ROUTE_PLAN_NOT_FOUND")
                .doesNotContain("secret-query");
    }

    @Test
    void shouldLogBestMatchingPatternWithoutRawInvalidPathSegment_whenTypeMismatches() throws NoSuchMethodException {
        // given
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/routes/eyJ-secret-jwt-segment");
        request.setQueryString("token=secret-query");
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/v1/routes/{routeId}");
        MethodArgumentTypeMismatchException ex = new MethodArgumentTypeMismatchException(
                "eyJ-secret-jwt-segment",
                UUID.class,
                "routeId",
                new MethodParameter(Object.class.getMethod("equals", Object.class), 0),
                new IllegalArgumentException("bad uuid"));

        // when
        var problem = handler.handleTypeMismatch(ex, request);

        // then
        assertThat(problem.getStatus()).isEqualTo(400);
        assertThat(logAppender.list).hasSize(1);
        assertThat(logAppender.list.getFirst().getFormattedMessage())
                .isEqualTo(
                        "event=domain_error method=GET path=/api/v1/routes/{routeId} status=400 code=INVALID_PARAMETER")
                .doesNotContain("eyJ-secret-jwt-segment")
                .doesNotContain("secret-query");
    }
}
