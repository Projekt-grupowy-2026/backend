package pl.projektgrupowy.logistics.tracking.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwt;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pl.projektgrupowy.logistics.testsupport.WebSliceTest;
import pl.projektgrupowy.logistics.tracking.TripStepEtaSummary;

@WebSliceTest(TripQueryController.class)
class TripQueryControllerTest {

    private static final UUID TRIP_ID = UUID.fromString("6d5f7c11-22e3-44a5-8899-aabbccddeeff");
    private static final UUID ASSIGNMENT_ID = UUID.fromString("b6a0a5d4-c3f2-4c2b-9f8a-6c8c0f1a2b3c");
    private static final UUID ROUTE_ID = UUID.fromString("8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11");
    private static final UUID START_POINT_ID = UUID.fromString("a1a1a1a1-a1a1-4a1a-8a1a-a1a1a1a1a1a1");
    private static final UUID STOP_POINT_ID = UUID.fromString("b2b2b2b2-b2b2-4b2b-8b2b-b2b2b2b2b2b2");
    private static final UUID END_POINT_ID = UUID.fromString("c3c3c3c3-c3c3-4c3c-8c3c-c3c3c3c3c3c3");

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private TripQueryService tripQueryService;

    @Nested
    class Authorization {

        @ParameterizedTest(name = "{0}")
        @CsvSource({
            "unauthenticated list trips, /api/v1/trips",
            "unauthenticated get trip, /api/v1/trips/6d5f7c11-22e3-44a5-8899-aabbccddeeff"
        })
        void shouldReturnUnauthorized_whenRequestHasNoToken(String description, String path) {
            // when
            var result = mvc.get().uri(path);

            // then
            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
            "driver listing trips, /api/v1/trips, driver",
            "client listing trips, /api/v1/trips, client",
            "unknown role listing trips, /api/v1/trips, offline_access",
            "client reading trip details, /api/v1/trips/6d5f7c11-22e3-44a5-8899-aabbccddeeff, client",
            "unknown role reading trip details, /api/v1/trips/6d5f7c11-22e3-44a5-8899-aabbccddeeff, offline_access"
        })
        void shouldReturnForbidden_whenCallerLacksRequiredRole(String description, String path, String role) {
            // when
            var result = mvc.get().uri(path).with(keycloakJwt("user-1", role));

            // then
            assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        }
    }

    @Nested
    class ListTrips {

        @Test
        void shouldReturnTripMonitoringItems_whenDispatcherListsTrips() {
            // given
            TripStepEtaSummary eta = new TripStepEtaSummary(
                    TRIP_ID,
                    STOP_POINT_ID,
                    Instant.parse("2026-12-10T10:15:00Z"),
                    0,
                    "ON_TIME",
                    Instant.parse("2026-12-10T09:05:13Z"));
            when(tripQueryService.listTrips(null))
                    .thenReturn(new TripListResponse(List.of(new TripMonitoringItemResponse(
                            TRIP_ID,
                            ASSIGNMENT_ID,
                            ROUTE_ID,
                            TripExecutionStatus.IN_PROGRESS,
                            Instant.parse("2026-12-10T08:30:00Z"),
                            null,
                            null,
                            eta,
                            null,
                            null))));

            // when
            var result = mvc.get().uri("/api/v1/trips").with(keycloakJwt("dispatcher-1", "dispatcher"));

            // then
            assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                    {
                      "items": [
                        {
                          "id": "6d5f7c11-22e3-44a5-8899-aabbccddeeff",
                          "assignmentId": "b6a0a5d4-c3f2-4c2b-9f8a-6c8c0f1a2b3c",
                          "routePlanId": "8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11",
                          "status": "IN_PROGRESS",
                          "startedAt": "2026-12-10T08:30:00Z",
                          "completedAt": null,
                          "lastPosition": null,
                          "eta": {
                            "tripId": "6d5f7c11-22e3-44a5-8899-aabbccddeeff",
                            "routeStepId": "b2b2b2b2-b2b2-4b2b-8b2b-b2b2b2b2b2b2",
                            "estimatedArrivalAt": "2026-12-10T10:15:00Z",
                            "delayMinutes": 0,
                            "delayStatus": "ON_TIME",
                            "calculatedAt": "2026-12-10T09:05:13Z"
                          }
                        }
                      ]
                    }
                    """);
        }

        @ParameterizedTest(name = "filter status={0}")
        @EnumSource(TripExecutionStatus.class)
        void shouldForwardStatusFilter_whenDispatcherFiltersTripsByStatus(TripExecutionStatus status) {
            // given
            when(tripQueryService.listTrips(status))
                    .thenReturn(new TripListResponse(List.of(new TripMonitoringItemResponse(
                            TRIP_ID, ASSIGNMENT_ID, ROUTE_ID, status, null, null, null, null, null, null))));

            // when
            var result = mvc.get()
                    .uri("/api/v1/trips")
                    .param("status", status.name())
                    .with(keycloakJwt("dispatcher-1", "dispatcher"));

            // then
            assertThat(result)
                    .hasStatusOk()
                    .bodyJson()
                    .extractingPath("$.items[0].status")
                    .isEqualTo(status.name());
        }

        @Test
        void shouldReturnProblemDetailBadRequest_whenStatusQueryParamIsInvalid() {
            // when
            var result = mvc.get()
                    .uri("/api/v1/trips")
                    .param("status", "UNKNOWN")
                    .with(keycloakJwt("dispatcher-1", "dispatcher"));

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
    class GetTrip {

        @ParameterizedTest(name = "{0} reads trip details")
        @CsvSource({"dispatcher, dispatcher-1, dispatcher", "driver, driver-1, driver"})
        void shouldReturnTripDetails_whenDispatcherOrDriverRequestsTrip(
                String description, String subject, String role) {
            // given
            when(tripQueryService.getTrip(TRIP_ID)).thenReturn(sampleTripDetails());

            // when
            var result = mvc.get().uri("/api/v1/trips/{tripId}", TRIP_ID).with(keycloakJwt(subject, role));

            // then
            assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                    {
                      "trip": {
                        "id": "6d5f7c11-22e3-44a5-8899-aabbccddeeff",
                        "assignmentId": "b6a0a5d4-c3f2-4c2b-9f8a-6c8c0f1a2b3c",
                        "routePlanId": "8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11",
                        "status": "IN_PROGRESS",
                        "startedAt": "2026-12-10T08:30:00Z",
                        "completedAt": null
                      },
                      "route": {
                        "id": "8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11",
                        "name": "Gdansk-Warsaw delivery",
                        "status": "ASSIGNED",
                        "plannedStartAt": "2026-12-10T08:30:00Z",
                        "startPointName": "Gdansk depot",
                        "endPointName": "Warsaw warehouse",
                        "plannedEndAt": "2026-12-10T14:00:00Z",
                        "createdAt": "2026-12-10T08:00:00Z",
                        "updatedAt": "2026-12-10T08:00:00Z",
                        "points": [
                          {
                            "id": "a1a1a1a1-a1a1-4a1a-8a1a-a1a1a1a1a1a1",
                            "sequence": 1,
                            "pointType": "START",
                            "name": "Gdansk depot",
                            "location": { "latitude": 54.352, "longitude": 18.6466 }
                          },
                          {
                            "id": "b2b2b2b2-b2b2-4b2b-8b2b-b2b2b2b2b2b2",
                            "sequence": 2,
                            "pointType": "STOP",
                            "name": "Lodz warehouse",
                            "location": { "latitude": 51.7592, "longitude": 19.455 },
                            "stopType": "UNLOADING",
                            "plannedDurationSeconds": 1800
                          },
                          {
                            "id": "c3c3c3c3-c3c3-4c3c-8c3c-c3c3c3c3c3c3",
                            "sequence": 3,
                            "pointType": "END",
                            "name": "Warsaw warehouse",
                            "location": { "latitude": 52.2297, "longitude": 21.0122 }
                          }
                        ]
                      },
                      "steps": [
                        {
                          "sequence": 1,
                          "stepType": "SEGMENT",
                          "point": {
                            "id": "b2b2b2b2-b2b2-4b2b-8b2b-b2b2b2b2b2b2",
                            "sequence": 2,
                            "pointType": "STOP",
                            "name": "Lodz warehouse"
                          },
                          "execution": {
                            "tripId": "6d5f7c11-22e3-44a5-8899-aabbccddeeff",
                            "stepId": "5b5e8c82-b08c-4c73-b56b-7756bb8a4c20",
                            "status": "IN_PROGRESS",
                            "startedAt": "2026-12-10T08:31:00Z",
                            "completedAt": null
                          },
                          "eta": null
                        }
                      ]
                    }
                    """);
        }

        @Test
        void shouldReturnProblemDetailNotFound_whenTripDoesNotExist() {
            // given
            when(tripQueryService.getTrip(TRIP_ID)).thenThrow(new TripExecutionNotFoundException(TRIP_ID));

            // when
            var result =
                    mvc.get().uri("/api/v1/trips/{tripId}", TRIP_ID).with(keycloakJwt("dispatcher-1", "dispatcher"));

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
        void shouldReturnProblemDetailBadRequest_whenTripIdIsNotValidUuid() {
            // when
            var result = mvc.get().uri("/api/v1/trips/not-a-uuid").with(keycloakJwt("dispatcher-1", "dispatcher"));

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

    private static TripDetailsResponse sampleTripDetails() {
        return new TripDetailsResponse(
                new TripExecutionResponse(
                        TRIP_ID,
                        ASSIGNMENT_ID,
                        ROUTE_ID,
                        TripExecutionStatus.IN_PROGRESS,
                        Instant.parse("2026-12-10T08:30:00Z"),
                        null),
                new TripRoutePlanResponse(
                        ROUTE_ID,
                        "Gdansk-Warsaw delivery",
                        "ASSIGNED",
                        Instant.parse("2026-12-10T08:30:00Z"),
                        "Gdansk depot",
                        "Warsaw warehouse",
                        Instant.parse("2026-12-10T14:00:00Z"),
                        Instant.parse("2026-12-10T08:00:00Z"),
                        Instant.parse("2026-12-10T08:00:00Z"),
                        List.of(
                                new TripRoutePointResponse(
                                        START_POINT_ID,
                                        1,
                                        "START",
                                        "Gdansk depot",
                                        new TripGeoPointResponse(54.352, 18.6466),
                                        null,
                                        null,
                                        null),
                                new TripRoutePointResponse(
                                        STOP_POINT_ID,
                                        2,
                                        "STOP",
                                        "Lodz warehouse",
                                        new TripGeoPointResponse(51.7592, 19.455),
                                        "UNLOADING",
                                        1800,
                                        null),
                                new TripRoutePointResponse(
                                        END_POINT_ID,
                                        3,
                                        "END",
                                        "Warsaw warehouse",
                                        new TripGeoPointResponse(52.2297, 21.0122),
                                        null,
                                        null,
                                        null)),
                        null),
                List.of(new TripStepDetailsResponse(
                        1,
                        "SEGMENT",
                        new TripRoutePointResponse(
                                STOP_POINT_ID,
                                2,
                                "STOP",
                                "Lodz warehouse",
                                new TripGeoPointResponse(51.7592, 19.455),
                                "UNLOADING",
                                1800,
                                null),
                        new TripStepExecutionResponse(
                                UUID.fromString("21f2a9e0-c5e8-4ef0-9f3e-01d2e3f4a5b6"),
                                TRIP_ID,
                                UUID.fromString("5b5e8c82-b08c-4c73-b56b-7756bb8a4c20"),
                                TripExecutionStatus.IN_PROGRESS,
                                Instant.parse("2026-12-10T08:31:00Z"),
                                null),
                        Instant.parse("2026-12-10T08:30:00Z"),
                        Instant.parse("2026-12-10T11:30:00Z"),
                        null)));
    }
}
