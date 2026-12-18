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

@WebSliceTest(TripLifecycleController.class)
class TripLifecycleControllerTest {

    private static final UUID TRIP_ID = UUID.fromString("6d5f7c11-22e3-44a5-8899-aabbccddeeff");
    private static final UUID ASSIGNMENT_ID = UUID.fromString("b6a0a5d4-c3f2-4c2b-9f8a-6c8c0f1a2b3c");
    private static final UUID ROUTE_ID = UUID.fromString("8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11");

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private TripExecutionService tripExecutionService;

    @Nested
    class Authorization {

        @ParameterizedTest(name = "{0}")
        @CsvSource({
            "unauthenticated start, /api/v1/trips/6d5f7c11-22e3-44a5-8899-aabbccddeeff/start",
            "unauthenticated finish, /api/v1/trips/6d5f7c11-22e3-44a5-8899-aabbccddeeff/finish"
        })
        void shouldReturnUnauthorized_whenRequestHasNoToken(String description, String path) {
            // when
            var result = mvc.post().uri(path);

            // then
            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
            "dispatcher starting trip, /api/v1/trips/6d5f7c11-22e3-44a5-8899-aabbccddeeff/start, dispatcher",
            "client starting trip, /api/v1/trips/6d5f7c11-22e3-44a5-8899-aabbccddeeff/start, client",
            "unknown role starting trip, /api/v1/trips/6d5f7c11-22e3-44a5-8899-aabbccddeeff/start, offline_access",
            "dispatcher finishing trip, /api/v1/trips/6d5f7c11-22e3-44a5-8899-aabbccddeeff/finish, dispatcher",
            "client finishing trip, /api/v1/trips/6d5f7c11-22e3-44a5-8899-aabbccddeeff/finish, client",
            "unknown role finishing trip, /api/v1/trips/6d5f7c11-22e3-44a5-8899-aabbccddeeff/finish, offline_access"
        })
        void shouldReturnForbidden_whenCallerIsNotDriver(String description, String path, String role) {
            // when
            var result = mvc.post().uri(path).with(keycloakJwt("user-1", role));

            // then
            assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        }
    }

    @Nested
    class StartTrip {

        @Test
        void shouldReturnInProgressTrip_whenDriverStartsTrip() {
            // given
            when(tripExecutionService.startTrip(TRIP_ID))
                    .thenReturn(new TripExecutionResponse(
                            TRIP_ID,
                            ASSIGNMENT_ID,
                            ROUTE_ID,
                            TripExecutionStatus.IN_PROGRESS,
                            Instant.parse("2026-12-10T08:30:00Z"),
                            null));

            // when
            var result =
                    mvc.post().uri("/api/v1/trips/{tripId}/start", TRIP_ID).with(keycloakJwt("driver-1", "driver"));

            // then
            assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                    {
                      "id": "6d5f7c11-22e3-44a5-8899-aabbccddeeff",
                      "assignmentId": "b6a0a5d4-c3f2-4c2b-9f8a-6c8c0f1a2b3c",
                      "routePlanId": "8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11",
                      "status": "IN_PROGRESS",
                      "startedAt": "2026-12-10T08:30:00Z",
                      "completedAt": null
                    }
                    """);
        }

        @Test
        void shouldReturnProblemDetailNotFound_whenTripDoesNotExist() {
            // given
            when(tripExecutionService.startTrip(TRIP_ID)).thenThrow(new TripExecutionNotFoundException(TRIP_ID));

            // when
            var result =
                    mvc.post().uri("/api/v1/trips/{tripId}/start", TRIP_ID).with(keycloakJwt("driver-1", "driver"));

            // then
            assertThat(result)
                    .hasStatus(HttpStatus.NOT_FOUND)
                    .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                    .bodyJson()
                    .isLenientlyEqualTo("""
                            {
                              "status": 404,
                              "code": "TRIP_NOT_FOUND"
                            }
                            """);
        }

        @Test
        void shouldReturnProblemDetailConflict_whenTransitionIsInvalid() {
            // given
            when(tripExecutionService.startTrip(TRIP_ID))
                    .thenThrow(new TripExecutionConflictException("Already started"));

            // when
            var result =
                    mvc.post().uri("/api/v1/trips/{tripId}/start", TRIP_ID).with(keycloakJwt("driver-1", "driver"));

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
        void shouldReturnProblemDetailBadRequest_whenTripIdIsNotValidUuid() {
            // when
            var result = mvc.post().uri("/api/v1/trips/not-a-uuid/start").with(keycloakJwt("driver-1", "driver"));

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
    class FinishTrip {

        @Test
        void shouldReturnCompletedTrip_whenDriverFinishesTrip() {
            // given
            when(tripExecutionService.finishTrip(TRIP_ID))
                    .thenReturn(new TripExecutionResponse(
                            TRIP_ID,
                            ASSIGNMENT_ID,
                            ROUTE_ID,
                            TripExecutionStatus.COMPLETED,
                            Instant.parse("2026-12-10T08:30:00Z"),
                            Instant.parse("2026-12-10T14:25:00Z")));

            // when
            var result =
                    mvc.post().uri("/api/v1/trips/{tripId}/finish", TRIP_ID).with(keycloakJwt("driver-1", "driver"));

            // then
            assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                    {
                      "id": "6d5f7c11-22e3-44a5-8899-aabbccddeeff",
                      "assignmentId": "b6a0a5d4-c3f2-4c2b-9f8a-6c8c0f1a2b3c",
                      "routePlanId": "8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11",
                      "status": "COMPLETED",
                      "startedAt": "2026-12-10T08:30:00Z",
                      "completedAt": "2026-12-10T14:25:00Z"
                    }
                    """);
        }

        @Test
        void shouldReturnProblemDetailConflict_whenFinishingPlannedTrip() {
            // given
            when(tripExecutionService.finishTrip(TRIP_ID))
                    .thenThrow(new TripExecutionConflictException("Trip is not in progress"));

            // when
            var result =
                    mvc.post().uri("/api/v1/trips/{tripId}/finish", TRIP_ID).with(keycloakJwt("driver-1", "driver"));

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
    }
}
