package pl.projektgrupowy.logistics.tracking.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwt;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pl.projektgrupowy.logistics.testsupport.WebSliceTest;
import pl.projektgrupowy.logistics.tracking.internal.InvalidLocationException.FieldValidationError;

@WebSliceTest(VehicleLocationController.class)
class VehicleLocationControllerTest {

    private static final UUID TRIP_ID = UUID.fromString("6d5f7c11-22e3-44a5-8899-aabbccddeeff");
    private static final String VALID_PAYLOAD = """
            {
              "recordedAt": "2026-12-10T09:05:12Z",
              "position": {
                "latitude": 54.352,
                "longitude": 18.6466
              },
              "speedKmh": 63.5,
              "sharingState": "ENABLED"
            }
            """;

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private VehicleLocationService vehicleLocationService;

    @Nested
    class Authorization {

        @Test
        void shouldReturnUnauthorized_whenRequestHasNoToken() {
            // when
            var result = mvc.post()
                    .uri("/api/v1/trips/{tripId}/locations", TRIP_ID)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_PAYLOAD);

            // then
            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
            "dispatcher submitting location, dispatcher",
            "client submitting location, client",
            "unknown role submitting location, offline_access"
        })
        void shouldReturnForbidden_whenCallerIsNotDriver(String description, String role) {
            // when
            var result = mvc.post()
                    .uri("/api/v1/trips/{tripId}/locations", TRIP_ID)
                    .with(keycloakJwt("user-1", role))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_PAYLOAD);

            // then
            assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        }

        @Test
        void shouldReturnUnauthorized_whenLatestLocationRequestHasNoToken() {
            // when
            var result = mvc.get().uri("/api/v1/trips/{tripId}/locations/latest", TRIP_ID);

            // then
            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
            "driver reading latest location, driver",
            "client reading latest location, client",
            "unknown role reading latest location, offline_access"
        })
        void shouldReturnForbidden_whenCallerIsNotDispatcherReadingLatestLocation(String description, String role) {
            // when
            var result = mvc.get()
                    .uri("/api/v1/trips/{tripId}/locations/latest", TRIP_ID)
                    .with(keycloakJwt("user-1", role));

            // then
            assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        }
    }

    @Nested
    class GetLatestLocation {

        @Test
        void shouldReturnLatestLocation_whenDispatcherRequestsLatestLocation() {
            // given
            when(vehicleLocationService.getLatestLocation(TRIP_ID))
                    .thenReturn(new LocationSampleResponse(
                            Instant.parse("2026-12-10T09:05:12Z"),
                            Instant.parse("2026-12-10T09:05:13Z"),
                            new TripGeoPointResponse(54.352, 18.6466),
                            new BigDecimal("63.50"),
                            SharingState.DISABLED));

            // when
            var result = mvc.get()
                    .uri("/api/v1/trips/{tripId}/locations/latest", TRIP_ID)
                    .with(keycloakJwt("dispatcher-1", "dispatcher"));

            // then
            assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                    {
                      "recordedAt": "2026-12-10T09:05:12Z",
                      "receivedAt": "2026-12-10T09:05:13Z",
                      "position": {
                        "latitude": 54.352,
                        "longitude": 18.6466
                      },
                      "speedKmh": 63.5,
                      "sharingState": "DISABLED"
                    }
                    """);
        }

        @Test
        void shouldReturnProblemDetailLocationNotFound_whenTripHasNoRecordedPositions() {
            // given
            when(vehicleLocationService.getLatestLocation(TRIP_ID))
                    .thenThrow(new VehicleLocationNotFoundException(TRIP_ID));

            // when
            var result = mvc.get()
                    .uri("/api/v1/trips/{tripId}/locations/latest", TRIP_ID)
                    .with(keycloakJwt("dispatcher-1", "dispatcher"));

            // then
            assertThat(result)
                    .hasStatus(HttpStatus.NOT_FOUND)
                    .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                    .bodyJson()
                    .isLenientlyEqualTo("""
                            {
                              "status": 404,
                              "title": "Location Not Found",
                              "code": "LOCATION_NOT_FOUND"
                            }
                            """);
        }

        @Test
        void shouldReturnProblemDetailTripNotFound_whenTripDoesNotExistForLatestLocation() {
            // given
            when(vehicleLocationService.getLatestLocation(TRIP_ID))
                    .thenThrow(new TripExecutionNotFoundException(TRIP_ID));

            // when
            var result = mvc.get()
                    .uri("/api/v1/trips/{tripId}/locations/latest", TRIP_ID)
                    .with(keycloakJwt("dispatcher-1", "dispatcher"));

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
    }

    @Nested
    class IngestLocation {

        @Test
        void shouldReturnCreatedSample_whenDriverSubmitsValidPayload() {
            // given
            when(vehicleLocationService.recordLocation(eq(TRIP_ID), any(LocationIngestionRequest.class)))
                    .thenReturn(new LocationSampleResponse(
                            Instant.parse("2026-12-10T09:05:12Z"),
                            Instant.parse("2026-12-10T09:05:13Z"),
                            new TripGeoPointResponse(54.352, 18.6466),
                            new BigDecimal("63.50"),
                            SharingState.ENABLED));

            // when
            var result = mvc.post()
                    .uri("/api/v1/trips/{tripId}/locations", TRIP_ID)
                    .with(keycloakJwt("driver-1", "driver"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_PAYLOAD);

            // then
            assertThat(result).hasStatus(HttpStatus.CREATED).bodyJson().isLenientlyEqualTo("""
                    {
                      "recordedAt": "2026-12-10T09:05:12Z",
                      "receivedAt": "2026-12-10T09:05:13Z",
                      "position": {
                        "latitude": 54.352,
                        "longitude": 18.6466
                      },
                      "speedKmh": 63.5,
                      "sharingState": "ENABLED"
                    }
                    """);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("pl.projektgrupowy.logistics.tracking.internal.VehicleLocationControllerTest#invalidPayloads")
        void shouldReturnProblemDetailBadRequest_whenPayloadFailsBeanValidation(
                String description, String expectedField, String payload) {
            // when
            var result = mvc.post()
                    .uri("/api/v1/trips/{tripId}/locations", TRIP_ID)
                    .with(keycloakJwt("driver-1", "driver"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(payload);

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
            assertThat(result).bodyJson().extractingPath("$.errors[0].field").isEqualTo(expectedField);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("pl.projektgrupowy.logistics.tracking.internal.VehicleLocationControllerTest#malformedPayloads")
        void shouldReturnProblemDetailMalformedRequest_whenPayloadIsUnreadable(String description, String payload) {
            // when
            var result = mvc.post()
                    .uri("/api/v1/trips/{tripId}/locations", TRIP_ID)
                    .with(keycloakJwt("driver-1", "driver"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(payload);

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
        }

        @Test
        void shouldReturnProblemDetailBadRequest_whenTripIdIsNotValidUuid() {
            // when
            var result = mvc.post()
                    .uri("/api/v1/trips/not-a-uuid/locations")
                    .with(keycloakJwt("driver-1", "driver"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_PAYLOAD);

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

        @Test
        void shouldReturnProblemDetailNotFound_whenTripDoesNotExist() {
            // given
            when(vehicleLocationService.recordLocation(eq(TRIP_ID), any(LocationIngestionRequest.class)))
                    .thenThrow(new TripExecutionNotFoundException(TRIP_ID));

            // when
            var result = mvc.post()
                    .uri("/api/v1/trips/{tripId}/locations", TRIP_ID)
                    .with(keycloakJwt("driver-1", "driver"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_PAYLOAD);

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
        void shouldReturnProblemDetailBadRequest_whenServiceThrowsInvalidLocation() {
            // given
            when(vehicleLocationService.recordLocation(eq(TRIP_ID), any(LocationIngestionRequest.class)))
                    .thenThrow(new InvalidLocationException(
                            "Location validation failed",
                            List.of(new FieldValidationError(
                                    "recordedAt", "must not be more than PT5S in the future"))));

            // when
            var result = mvc.post()
                    .uri("/api/v1/trips/{tripId}/locations", TRIP_ID)
                    .with(keycloakJwt("driver-1", "driver"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_PAYLOAD);

            // then
            assertThat(result)
                    .hasStatus(HttpStatus.BAD_REQUEST)
                    .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                    .bodyJson()
                    .isLenientlyEqualTo("""
                            {
                              "status": 400,
                              "title": "Validation Error",
                              "detail": "Request validation failed",
                              "code": "VALIDATION_ERROR",
                              "errors": [
                                {
                                  "field": "recordedAt",
                                  "message": "must not be more than PT5S in the future"
                                }
                              ]
                            }
                            """);
        }

        @Test
        void shouldReturnProblemDetailConflict_whenTripIsNotInProgress() {
            // given
            when(vehicleLocationService.recordLocation(eq(TRIP_ID), any(LocationIngestionRequest.class)))
                    .thenThrow(new TripExecutionConflictException("Trip is not in progress"));

            // when
            var result = mvc.post()
                    .uri("/api/v1/trips/{tripId}/locations", TRIP_ID)
                    .with(keycloakJwt("driver-1", "driver"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_PAYLOAD);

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

    static Stream<Arguments> invalidPayloads() {
        return Stream.of(
                Arguments.of("missing recordedAt", "recordedAt", """
                        {
                          "position": { "latitude": 54.352, "longitude": 18.6466 },
                          "speedKmh": 63.5,
                          "sharingState": "ENABLED"
                        }
                        """),
                Arguments.of("missing position", "position", """
                        {
                          "recordedAt": "2026-12-10T09:05:12Z",
                          "speedKmh": 63.5,
                          "sharingState": "ENABLED"
                        }
                        """),
                Arguments.of("missing latitude", "position.latitude", """
                        {
                          "recordedAt": "2026-12-10T09:05:12Z",
                          "position": { "longitude": 18.6466 },
                          "speedKmh": 63.5,
                          "sharingState": "ENABLED"
                        }
                        """),
                Arguments.of("missing longitude", "position.longitude", """
                        {
                          "recordedAt": "2026-12-10T09:05:12Z",
                          "position": { "latitude": 54.352 },
                          "speedKmh": 63.5,
                          "sharingState": "ENABLED"
                        }
                        """),
                Arguments.of("latitude above 90", "position.latitude", """
                        {
                          "recordedAt": "2026-12-10T09:05:12Z",
                          "position": { "latitude": 90.1, "longitude": 18.6466 },
                          "speedKmh": 63.5,
                          "sharingState": "ENABLED"
                        }
                        """),
                Arguments.of("latitude below -90", "position.latitude", """
                        {
                          "recordedAt": "2026-12-10T09:05:12Z",
                          "position": { "latitude": -90.1, "longitude": 18.6466 },
                          "speedKmh": 63.5,
                          "sharingState": "ENABLED"
                        }
                        """),
                Arguments.of("longitude above 180", "position.longitude", """
                        {
                          "recordedAt": "2026-12-10T09:05:12Z",
                          "position": { "latitude": 54.352, "longitude": 180.1 },
                          "speedKmh": 63.5,
                          "sharingState": "ENABLED"
                        }
                        """),
                Arguments.of("longitude below -180", "position.longitude", """
                        {
                          "recordedAt": "2026-12-10T09:05:12Z",
                          "position": { "latitude": 54.352, "longitude": -180.1 },
                          "speedKmh": 63.5,
                          "sharingState": "ENABLED"
                        }
                        """),
                Arguments.of("speedKmh exceeding max", "speedKmh", """
                        {
                          "recordedAt": "2026-12-10T09:05:12Z",
                          "position": { "latitude": 54.352, "longitude": 18.6466 },
                          "speedKmh": 1000000.00,
                          "sharingState": "ENABLED"
                        }
                        """),
                Arguments.of("negative speedKmh", "speedKmh", """
                        {
                          "recordedAt": "2026-12-10T09:05:12Z",
                          "position": { "latitude": 54.352, "longitude": 18.6466 },
                          "speedKmh": -0.1,
                          "sharingState": "ENABLED"
                        }
                        """),
                Arguments.of("missing speedKmh", "speedKmh", """
                        {
                          "recordedAt": "2026-12-10T09:05:12Z",
                          "position": { "latitude": 54.352, "longitude": 18.6466 },
                          "sharingState": "ENABLED"
                        }
                        """),
                Arguments.of("missing sharingState", "sharingState", """
                        {
                          "recordedAt": "2026-12-10T09:05:12Z",
                          "position": { "latitude": 54.352, "longitude": 18.6466 },
                          "speedKmh": 63.5
                        }
                        """));
    }

    static Stream<Arguments> malformedPayloads() {
        return Stream.of(
                Arguments.of("invalid sharingState", """
                        {
                          "recordedAt": "2026-12-10T09:05:12Z",
                          "position": { "latitude": 54.352, "longitude": 18.6466 },
                          "speedKmh": 63.5,
                          "sharingState": "PAUSED"
                        }
                        """),
                Arguments.of("invalid recordedAt timestamp", """
                        {
                          "recordedAt": "not-an-instant",
                          "position": { "latitude": 54.352, "longitude": 18.6466 },
                          "speedKmh": 63.5,
                          "sharingState": "ENABLED"
                        }
                        """),
                Arguments.of("unknown json property", """
                        {
                          "recordedAt": "2026-12-10T09:05:12Z",
                          "position": { "latitude": 54.352, "longitude": 18.6466 },
                          "speedKmh": 63.5,
                          "sharingState": "ENABLED",
                          "driverParticipantId": "11111111-1111-1111-1111-111111111111"
                        }
                        """),
                Arguments.of("malformed json", "{broken"));
    }
}
