package pl.projektgrupowy.logistics.tracking.internal;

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

class TrackingExceptionHandlerTest {

    private final TrackingExceptionHandler handler = new TrackingExceptionHandler();
    private Logger handlerLogger;
    private ListAppender<ILoggingEvent> logAppender;

    @BeforeEach
    void attachLogAppender() {
        handlerLogger = (Logger) LoggerFactory.getLogger(TrackingExceptionHandler.class);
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
    void shouldLogStructuredWarnWithoutExceptionMessage_whenLocationIsInvalid() {
        // given
        MockHttpServletRequest request =
                new MockHttpServletRequest("POST", "/api/v1/trips/123/locations\r\n\t\u2029check");
        request.setQueryString("token=secret-query");
        InvalidLocationException ex = new InvalidLocationException(
                "gps-54.352-18.6466",
                List.of(new InvalidLocationException.FieldValidationError("position", "invalid")));

        // when
        var problem = handler.handleInvalidLocation(ex, request);

        // then
        assertThat(problem.getStatus()).isEqualTo(400);
        assertThat(logAppender.list).hasSize(1);
        ILoggingEvent event = logAppender.list.getFirst();
        assertThat(event.getLevel()).isEqualTo(Level.WARN);
        assertThat(event.getThrowableProxy()).isNull();
        assertThat(event.getFormattedMessage())
                .isEqualTo(
                        "event=domain_error method=POST path=/api/v1/trips/123/locations____check status=400 code=VALIDATION_ERROR")
                .doesNotContain("gps-54.352")
                .doesNotContain("secret-query");
    }

    @Test
    void shouldLogStructuredWarn_whenTripAccessDenied() {
        // given
        UUID tripId = UUID.fromString("6d5f7c11-22e3-44a5-8899-aabbccddeeff");
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/trips/" + tripId + "/start");
        request.setQueryString("token=secret-query");

        // when
        var problem = handler.handleAccessDenied(new TripExecutionAccessDeniedException(tripId), request);

        // then
        assertThat(problem.getStatus()).isEqualTo(403);
        assertThat(logAppender.list).hasSize(1);
        assertThat(logAppender.list.getFirst().getFormattedMessage())
                .isEqualTo("event=domain_error method=POST path=/api/v1/trips/" + tripId
                        + "/start status=403 code=TRIP_ACCESS_DENIED")
                .doesNotContain("secret-query");
    }

    @Test
    void shouldLogBestMatchingPatternWithoutRawInvalidPathSegment_whenTypeMismatches() throws NoSuchMethodException {
        // given
        MockHttpServletRequest request =
                new MockHttpServletRequest("POST", "/api/v1/trips/eyJ-secret-jwt-segment/start");
        request.setQueryString("token=secret-query");
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/v1/trips/{tripId}/start");
        MethodArgumentTypeMismatchException ex = new MethodArgumentTypeMismatchException(
                "eyJ-secret-jwt-segment",
                UUID.class,
                "tripId",
                new MethodParameter(Object.class.getMethod("equals", Object.class), 0),
                new IllegalArgumentException("bad uuid"));

        // when
        var problem = handler.handleTypeMismatch(ex, request);

        // then
        assertThat(problem.getStatus()).isEqualTo(400);
        assertThat(logAppender.list).hasSize(1);
        assertThat(logAppender.list.getFirst().getFormattedMessage())
                .isEqualTo(
                        "event=domain_error method=POST path=/api/v1/trips/{tripId}/start status=400 code=INVALID_PARAMETER")
                .doesNotContain("eyJ-secret-jwt-segment")
                .doesNotContain("secret-query");
    }
}
