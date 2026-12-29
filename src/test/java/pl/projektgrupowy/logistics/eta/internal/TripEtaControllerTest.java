package pl.projektgrupowy.logistics.eta.internal;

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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pl.projektgrupowy.logistics.testsupport.WebSliceTest;
import pl.projektgrupowy.logistics.tracking.TripStepEtaSummary;

@WebSliceTest(TripEtaController.class)
class TripEtaControllerTest {

    private static final UUID TRIP_ID = UUID.fromString("6d5f7c11-22e3-44a5-8899-aabbccddeeff");
    private static final UUID STEP_1_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID STEP_2_ID = UUID.fromString("22222222-2222-4222-8222-222222222222");

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private TripEtaQueryService tripEtaQueryService;

    @Nested
    class Authorization {

        @Test
        void shouldReturnUnauthorized_whenRequestHasNoToken() {
            // when
            var result = mvc.get().uri("/api/v1/trips/{tripId}/eta", TRIP_ID);

            // then
            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"driver, driver", "client, client", "unknown role, offline_access"})
        void shouldReturnForbidden_whenCallerIsNotDispatcher(String description, String role) {
            // when
            var result = mvc.get().uri("/api/v1/trips/{tripId}/eta", TRIP_ID).with(keycloakJwt("user-1", role));

            // then
            assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        }
    }

    @Nested
    class GetTripEta {

        @Test
        void shouldReturnTripEtaCollection_whenDispatcherRequestsExistingTrip() {
            // given
            Instant calculatedAt = Instant.parse("2026-12-10T09:05:13Z");
            Instant estimatedArrivalAt = Instant.parse("2026-12-10T10:15:00Z");
            when(tripEtaQueryService.getTripEta(TRIP_ID))
                    .thenReturn(List.of(
                            new TripStepEtaSummary(TRIP_ID, STEP_1_ID, estimatedArrivalAt, 0, "ON_TIME", calculatedAt),
                            new TripStepEtaSummary(TRIP_ID, STEP_2_ID, null, null, "UNKNOWN", calculatedAt)));

            // when
            var result = mvc.get()
                    .uri("/api/v1/trips/{tripId}/eta", TRIP_ID)
                    .with(keycloakJwt("dispatcher-1", "dispatcher"));

            // then
            assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                    [
                      {
                        "tripId": "6d5f7c11-22e3-44a5-8899-aabbccddeeff",
                        "routeStepId": "11111111-1111-4111-8111-111111111111",
                        "estimatedArrivalAt": "2026-12-10T10:15:00Z",
                        "delayMinutes": 0,
                        "delayStatus": "ON_TIME",
                        "calculatedAt": "2026-12-10T09:05:13Z"
                      },
                      {
                        "tripId": "6d5f7c11-22e3-44a5-8899-aabbccddeeff",
                        "routeStepId": "22222222-2222-4222-8222-222222222222",
                        "estimatedArrivalAt": null,
                        "delayMinutes": null,
                        "delayStatus": "UNKNOWN",
                        "calculatedAt": "2026-12-10T09:05:13Z"
                      }
                    ]
                    """);
        }

        @Test
        void shouldReturnEmptyArray_whenTripHasNoCalculatedEtaYet() {
            // given
            when(tripEtaQueryService.getTripEta(TRIP_ID)).thenReturn(List.of());

            // when
            var result = mvc.get()
                    .uri("/api/v1/trips/{tripId}/eta", TRIP_ID)
                    .with(keycloakJwt("dispatcher-1", "dispatcher"));

            // then
            assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("[]");
        }

        @Test
        void shouldReturnProblemDetailNotFound_whenTripDoesNotExist() {
            // given
            when(tripEtaQueryService.getTripEta(TRIP_ID)).thenThrow(new EtaTripNotFoundException(TRIP_ID));

            // when
            var result = mvc.get()
                    .uri("/api/v1/trips/{tripId}/eta", TRIP_ID)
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

        @Test
        void shouldReturnProblemDetailBadRequest_whenTripIdIsNotValidUuid() {
            // when
            var result = mvc.get().uri("/api/v1/trips/not-a-uuid/eta").with(keycloakJwt("dispatcher-1", "dispatcher"));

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
}
