package pl.projektgrupowy.logistics.tracking.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwt;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pl.projektgrupowy.logistics.testsupport.WebSliceTest;

@WebSliceTest(TripStepController.class)
class TripStepControllerTest {

    private static final UUID TRIP_ID = UUID.fromString("6d5f7c11-22e3-44a5-8899-aabbccddeeff");
    private static final UUID STEP_ID = UUID.fromString("5b5e8c82-b08c-4c73-b56b-7756bb8a4c20");
    private static final UUID EXECUTION_ID = UUID.fromString("21f2a9e0-c5e8-4ef0-9f3e-01d2e3f4a5b6");

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private TripStepExecutionService tripStepExecutionService;

    @Nested
    class Authorization {

        @ParameterizedTest(name = "{0}")
        @CsvSource({
            "unauthenticated start step, /api/v1/trips/6d5f7c11-22e3-44a5-8899-aabbccddeeff/steps/5b5e8c82-b08c-4c73-b56b-7756bb8a4c20/start",
            "unauthenticated finish step, /api/v1/trips/6d5f7c11-22e3-44a5-8899-aabbccddeeff/steps/5b5e8c82-b08c-4c73-b56b-7756bb8a4c20/finish"
        })
        void shouldReturnUnauthorized_whenRequestHasNoToken(String description, String path) {
            // when
            var result = mvc.post().uri(path);

            // then
            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
            "dispatcher starting step, /api/v1/trips/6d5f7c11-22e3-44a5-8899-aabbccddeeff/steps/5b5e8c82-b08c-4c73-b56b-7756bb8a4c20/start, dispatcher",
            "client starting step, /api/v1/trips/6d5f7c11-22e3-44a5-8899-aabbccddeeff/steps/5b5e8c82-b08c-4c73-b56b-7756bb8a4c20/start, client",
            "unknown role starting step, /api/v1/trips/6d5f7c11-22e3-44a5-8899-aabbccddeeff/steps/5b5e8c82-b08c-4c73-b56b-7756bb8a4c20/start, offline_access",
            "dispatcher finishing step, /api/v1/trips/6d5f7c11-22e3-44a5-8899-aabbccddeeff/steps/5b5e8c82-b08c-4c73-b56b-7756bb8a4c20/finish, dispatcher",
            "client finishing step, /api/v1/trips/6d5f7c11-22e3-44a5-8899-aabbccddeeff/steps/5b5e8c82-b08c-4c73-b56b-7756bb8a4c20/finish, client",
            "unknown role finishing step, /api/v1/trips/6d5f7c11-22e3-44a5-8899-aabbccddeeff/steps/5b5e8c82-b08c-4c73-b56b-7756bb8a4c20/finish, offline_access"
        })
        void shouldReturnForbidden_whenCallerIsNotDriver(String description, String path, String role) {
            // when
            var result = mvc.post().uri(path).with(keycloakJwt("user-1", role));

            // then
            assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        }
    }

    @Nested
    class StartStep {

        @Test
        void shouldReturnInProgressStep_whenDriverStartsStep() {
            // given
            when(tripStepExecutionService.startStep(TRIP_ID, STEP_ID))
                    .thenReturn(new TripStepExecutionResponse(
                            EXECUTION_ID,
                            TRIP_ID,
                            STEP_ID,
                            TripExecutionStatus.IN_PROGRESS,
                            Instant.parse("2026-12-10T08:31:00Z"),
                            null));

            // when
            var result = mvc.post()
                    .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", TRIP_ID, STEP_ID)
                    .with(keycloakJwt("driver-1", "driver"));

            // then
            assertThat(result).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                    {
                      "id": "21f2a9e0-c5e8-4ef0-9f3e-01d2e3f4a5b6",
                      "tripId": "6d5f7c11-22e3-44a5-8899-aabbccddeeff",
                      "stepId": "5b5e8c82-b08c-4c73-b56b-7756bb8a4c20",
                      "status": "IN_PROGRESS",
                      "startedAt": "2026-12-10T08:31:00Z",
                      "completedAt": null
                    }
                    """);
        }

        @Test
        void shouldReturnProblemDetailNotFound_whenStepDoesNotExist() {
            // given
            when(tripStepExecutionService.startStep(TRIP_ID, STEP_ID))
                    .thenThrow(new TripStepNotFoundException(TRIP_ID, STEP_ID));

            // when
            var result = mvc.post()
                    .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", TRIP_ID, STEP_ID)
                    .with(keycloakJwt("driver-1", "driver"));

            // then
            assertThat(result)
                    .hasStatus(HttpStatus.NOT_FOUND)
                    .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                    .bodyJson()
                    .isLenientlyEqualTo("""
                            {
                              "status": 404,
                              "code": "TRIP_STEP_NOT_FOUND"
                            }
                            """);
        }

        @Test
        void shouldReturnProblemDetailConflict_whenStepTransitionIsInvalid() {
            // given
            when(tripStepExecutionService.startStep(TRIP_ID, STEP_ID))
                    .thenThrow(new TripExecutionConflictException("Out of order"));

            // when
            var result = mvc.post()
                    .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", TRIP_ID, STEP_ID)
                    .with(keycloakJwt("driver-1", "driver"));

            // then
            assertThat(result)
                    .hasStatus(HttpStatus.CONFLICT)
                    .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                    .bodyJson()
                    .isLenientlyEqualTo("""
                            {
                              "status": 409,
                              "code": "TRIP_CONFLICT"
                            }
                            """);
        }

        @Test
        void shouldReturnProblemDetailBadRequest_whenStepIdIsNotValidUuid() {
            // when
            var result = mvc.post()
                    .uri("/api/v1/trips/{tripId}/steps/not-a-uuid/start", TRIP_ID)
                    .with(keycloakJwt("driver-1", "driver"));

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
        }
    }

    @Nested
    class FinishStep {

        @Test
        void shouldReturnCompletedStep_whenDriverFinishesStep() {
            // given
            when(tripStepExecutionService.finishStep(TRIP_ID, STEP_ID))
                    .thenReturn(new TripStepExecutionResponse(
                            EXECUTION_ID,
                            TRIP_ID,
                            STEP_ID,
                            TripExecutionStatus.COMPLETED,
                            Instant.parse("2026-12-10T08:31:00Z"),
                            Instant.parse("2026-12-10T11:30:00Z")));

            // when
            var result = mvc.post()
                    .uri("/api/v1/trips/{tripId}/steps/{stepId}/finish", TRIP_ID, STEP_ID)
                    .with(keycloakJwt("driver-1", "driver"));

            // then
            assertThat(result).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                    {
                      "id": "21f2a9e0-c5e8-4ef0-9f3e-01d2e3f4a5b6",
                      "tripId": "6d5f7c11-22e3-44a5-8899-aabbccddeeff",
                      "stepId": "5b5e8c82-b08c-4c73-b56b-7756bb8a4c20",
                      "status": "COMPLETED",
                      "startedAt": "2026-12-10T08:31:00Z",
                      "completedAt": "2026-12-10T11:30:00Z"
                    }
                    """);
        }
    }
}
