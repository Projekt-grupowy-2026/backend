package pl.projektgrupowy.logistics;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwt;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import pl.projektgrupowy.logistics.testsupport.WebSliceTest;

@WebSliceTest(GlobalExceptionHandlerTest.ThrowingTestController.class)
@Import(GlobalExceptionHandlerTest.ThrowingTestController.class)
class GlobalExceptionHandlerTest {

    @Autowired
    private MockMvcTester mvc;

    private Logger handlerLogger;
    private ListAppender<ILoggingEvent> logAppender;

    @BeforeEach
    void attachLogAppender() {
        handlerLogger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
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
    void shouldReturnSafeInternalErrorProblemDetailAndLogStructuredError_whenUnhandledExceptionOccurs() {
        // when
        var result = mvc.get()
                .uri("/test/errors/unhandled")
                .with(keycloakJwt("dispatcher-1", "dispatcher"))
                .exchange();

        // then
        assertThat(result)
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 500,
                          "title": "Internal Server Error",
                          "detail": "An unexpected error occurred",
                          "code": "INTERNAL_ERROR"
                        }
                        """);
        assertThat(result)
                .bodyText()
                .doesNotContain("secret-db-connection")
                .doesNotContain("IllegalStateException")
                .doesNotContain("at pl.");

        assertThat(logAppender.list).hasSize(1);
        ILoggingEvent event = logAppender.list.getFirst();
        assertThat(event.getLevel()).isEqualTo(Level.ERROR);
        assertThat(event.getFormattedMessage())
                .isEqualTo(
                        "event=unhandled_exception method=GET path=/test/errors/unhandled status=500 exceptionType=IllegalStateException");
        assertThat(event.getThrowableProxy()).isNotNull();
    }

    @Test
    void shouldPreserveUnauthorized_whenRequestHasNoToken() {
        // when
        var result = mvc.get().uri("/test/errors/dispatcher-only");

        // then
        assertThat(result)
                .hasStatus(HttpStatus.UNAUTHORIZED)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 401,
                          "code": "UNAUTHORIZED"
                        }
                        """);
    }

    @Test
    void shouldPreserveForbidden_whenAuthorizationDeniedByPreAuthorize() {
        // when
        var result = mvc.get().uri("/test/errors/dispatcher-only").with(keycloakJwt("driver-1", "driver"));

        // then
        assertThat(result)
                .hasStatus(HttpStatus.FORBIDDEN)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 403,
                          "code": "FORBIDDEN"
                        }
                        """);
        assertThat(logAppender.list).isEmpty();
    }

    @Test
    void shouldPreserveForbidden_whenAccessDeniedExceptionThrownInsideController() {
        // when
        var result = mvc.get().uri("/test/errors/access-denied").with(keycloakJwt("dispatcher-1", "dispatcher"));

        // then
        assertThat(result)
                .hasStatus(HttpStatus.FORBIDDEN)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 403,
                          "code": "FORBIDDEN"
                        }
                        """);
        assertThat(logAppender.list).isEmpty();
    }

    @Test
    void shouldReturnSafeProblemDetailAndLogWarn_whenResponseStatus4xxOccurs() {
        // when
        var result = mvc.get()
                .uri("/test/errors/status-404")
                .with(keycloakJwt("dispatcher-1", "dispatcher"))
                .exchange();

        // then
        assertThat(result)
                .hasStatus(HttpStatus.NOT_FOUND)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 404,
                          "title": "Not Found",
                          "detail": "Not Found"
                        }
                        """);
        assertThat(result).bodyText().doesNotContain("internal-secret-reason");

        assertThat(logAppender.list).hasSize(1);
        ILoggingEvent event = logAppender.list.getFirst();
        assertThat(event.getLevel()).isEqualTo(Level.WARN);
        assertThat(event.getFormattedMessage())
                .isEqualTo(
                        "event=http_error method=GET path=/test/errors/status-404 status=404 exceptionType=ResponseStatusException");
    }

    @Test
    void shouldMaskInternalDetail_whenResponseStatus500Occurs() {
        // when
        var result = mvc.get()
                .uri("/test/errors/status-500")
                .with(keycloakJwt("dispatcher-1", "dispatcher"))
                .exchange();

        // then
        assertThat(result)
                .hasStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 500,
                          "code": "INTERNAL_ERROR",
                          "detail": "An unexpected error occurred"
                        }
                        """);
        assertThat(result).bodyText().doesNotContain("internal-secret-reason");
    }

    @Test
    void shouldReturnBadRequestAndLogWithoutPayloadLeak_whenBeanValidationFails() {
        // when
        var result = mvc.post()
                .uri("/test/errors/validation")
                .with(keycloakJwt("dispatcher-1", "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "requiredField": "   ",
                          "extraSensitiveInput": "secret-user-payload"
                        }
                        """);

        // then
        assertThat(result)
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 400,
                          "code": "VALIDATION_ERROR"
                        }
                        """);
        assertThat(logAppender.list).hasSize(1);
        ILoggingEvent event = logAppender.list.getFirst();
        assertThat(event.getLevel()).isEqualTo(Level.WARN);
        assertThat(event.getFormattedMessage())
                .isEqualTo(
                        "event=request_validation_failed method=POST path=/test/errors/validation status=400 exceptionType=MethodArgumentNotValidException")
                .doesNotContain("secret-user-payload");
    }

    @Test
    void shouldReturnBadRequestAndLogWithoutBodyLeak_whenJsonIsMalformed() {
        // when
        var result = mvc.post()
                .uri("/test/errors/validation")
                .with(keycloakJwt("dispatcher-1", "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{bad-secret-json");

        // then
        assertThat(result)
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 400,
                          "code": "MALFORMED_REQUEST"
                        }
                        """);
        assertThat(logAppender.list).hasSize(1);
        assertThat(logAppender.list.getFirst().getFormattedMessage())
                .isEqualTo(
                        "event=request_validation_failed method=POST path=/test/errors/validation status=400 exceptionType=HttpMessageNotReadableException")
                .doesNotContain("bad-secret-json");
    }

    @Test
    void shouldReturnBadRequestAndLogWithoutRejectedValue_whenParameterTypeMismatches() {
        // when
        var result = mvc.get()
                .uri("/test/errors/param/not-a-uuid?token=secret-query")
                .with(keycloakJwt("dispatcher-1", "dispatcher"))
                .exchange();

        // then
        assertThat(result)
                .hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 400,
                          "code": "INVALID_PARAMETER"
                        }
                        """);
        assertThat(result).bodyText().doesNotContain("not-a-uuid");
        assertThat(logAppender.list).hasSize(1);
        assertThat(logAppender.list.getFirst().getFormattedMessage())
                .isEqualTo(
                        "event=request_validation_failed method=GET path=/test/errors/param/not-a-uuid status=400 exceptionType=MethodArgumentTypeMismatchException")
                .doesNotContain("secret-query");
    }

    @RestController
    @PreAuthorize("denyAll()")
    static class ThrowingTestController {

        @GetMapping("/test/errors/dispatcher-only")
        @PreAuthorize("hasRole('DISPATCHER')")
        String dispatcherOnly() {
            return "ok";
        }

        @GetMapping("/test/errors/unhandled")
        @PreAuthorize("hasRole('DISPATCHER')")
        String unhandled() {
            throw new IllegalStateException("secret-db-connection");
        }

        @GetMapping("/test/errors/access-denied")
        @PreAuthorize("hasRole('DISPATCHER')")
        String accessDenied() {
            throw new AccessDeniedException("secret-acl-reason");
        }

        @GetMapping("/test/errors/status-404")
        @PreAuthorize("hasRole('DISPATCHER')")
        String status404() {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "internal-secret-reason");
        }

        @GetMapping("/test/errors/status-500")
        @PreAuthorize("hasRole('DISPATCHER')")
        String status500() {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "internal-secret-reason");
        }

        @PostMapping("/test/errors/validation")
        @PreAuthorize("hasRole('DISPATCHER')")
        String validate(@Valid @RequestBody ValidationPayload payload) {
            return payload.requiredField();
        }

        @GetMapping("/test/errors/param/{id}")
        @PreAuthorize("hasRole('DISPATCHER')")
        String param(@PathVariable UUID id) {
            return id.toString();
        }

        record ValidationPayload(@NotBlank String requiredField, String extraSensitiveInput) {}
    }
}
