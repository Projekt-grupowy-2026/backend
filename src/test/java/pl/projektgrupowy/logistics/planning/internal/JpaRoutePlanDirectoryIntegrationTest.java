package pl.projektgrupowy.logistics.planning.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwt;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pl.projektgrupowy.logistics.planning.RouteId;
import pl.projektgrupowy.logistics.planning.RoutePlanDirectory;
import pl.projektgrupowy.logistics.planning.RouteStepSummary;
import pl.projektgrupowy.logistics.testsupport.ApplicationIntegrationTest;

@ApplicationIntegrationTest
@AutoConfigureMockMvc
class JpaRoutePlanDirectoryIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private RoutePlanDirectory routePlanDirectory;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldLoadOrderedStepsWithPostgisCoordinatesInBatch_whenQueryingRouteStepSummaries() {
        // given: two routes created via API (one with stop, one direct)
        UUID multiStopRouteId = createRoute("""
                {
                  "name": "Gdansk-Lodz-Warsaw",
                  "plannedStartAt": "2026-12-10T08:30:00Z",
                  "points": [
                    {
                      "pointType": "START",
                      "name": "Gdansk depot",
                      "location": { "latitude": 54.352, "longitude": 18.6466 }
                    },
                    {
                      "pointType": "STOP",
                      "name": "Lodz warehouse",
                      "location": { "latitude": 51.7592, "longitude": 19.455 },
                      "stopType": "UNLOADING",
                      "plannedDurationSeconds": 1800
                    },
                    {
                      "pointType": "END",
                      "name": "Warsaw warehouse",
                      "location": { "latitude": 52.2297, "longitude": 21.0122 }
                    }
                  ]
                }
                """);
        UUID directRouteId = createRoute("""
                {
                  "name": "Direct route",
                  "points": [
                    {
                      "pointType": "START",
                      "name": "A",
                      "location": { "latitude": 50.0647, "longitude": 19.945 }
                    },
                    {
                      "pointType": "END",
                      "name": "B",
                      "location": { "latitude": 51.1079, "longitude": 17.0385 }
                    }
                  ]
                }
                """);

        // when
        List<RouteStepSummary> singleRouteSteps = routePlanDirectory.findStepsByRouteId(new RouteId(multiStopRouteId));
        Map<RouteId, List<RouteStepSummary>> batchSteps = routePlanDirectory.findStepsByRouteIds(
                List.of(new RouteId(multiStopRouteId), new RouteId(directRouteId)));

        // then
        assertThat(singleRouteSteps).hasSize(3);
        assertThat(singleRouteSteps)
                .extracting(RouteStepSummary::sequenceNo, RouteStepSummary::stepType)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(1, "SEGMENT"),
                        org.assertj.core.groups.Tuple.tuple(2, "STOP"),
                        org.assertj.core.groups.Tuple.tuple(3, "SEGMENT"));

        RouteStepSummary seg1 = singleRouteSteps.get(0);
        assertThat(seg1.plannedDistanceMeters()).isGreaterThan(BigDecimal.ZERO);
        assertThat(seg1.plannedDurationSeconds()).isPositive();
        assertThat(seg1.plannedStartAt()).isEqualTo(Instant.parse("2026-12-10T08:30:00Z"));
        assertThat(seg1.plannedArrivalAt()).isAfter(seg1.plannedStartAt());
        assertThat(seg1.startLatitude()).isEqualTo(54.352);
        assertThat(seg1.startLongitude()).isEqualTo(18.6466);
        assertThat(seg1.endLatitude()).isEqualTo(51.7592);
        assertThat(seg1.endLongitude()).isEqualTo(19.455);

        RouteStepSummary stop = singleRouteSteps.get(1);
        assertThat(stop.plannedDistanceMeters()).isNull();
        assertThat(stop.plannedDurationSeconds()).isEqualTo(1800);
        assertThat(stop.plannedStartAt()).isEqualTo(seg1.plannedArrivalAt());
        assertThat(stop.plannedArrivalAt()).isEqualTo(seg1.plannedArrivalAt());
        assertThat(stop.name()).isEqualTo("Lodz warehouse");
        assertThat(stop.stopType()).isEqualTo("UNLOADING");
        assertThat(stop.startLatitude()).isEqualTo(51.7592);
        assertThat(stop.startLongitude()).isEqualTo(19.455);
        assertThat(stop.endLatitude()).isEqualTo(51.7592);
        assertThat(stop.endLongitude()).isEqualTo(19.455);

        assertThat(batchSteps.get(new RouteId(multiStopRouteId))).containsExactlyElementsOf(singleRouteSteps);
        assertThat(batchSteps.get(new RouteId(directRouteId))).hasSize(1);
        assertThat(batchSteps.get(new RouteId(directRouteId)).getFirst().plannedStartAt())
                .isNull();
        assertThat(routePlanDirectory.findStepsByRouteIds(List.of())).isEmpty();
    }

    private UUID createRoute(String payload) {
        var created = mvc.post()
                .uri("/api/v1/routes")
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload)
                .exchange();
        assertThat(created).hasStatus(HttpStatus.CREATED);
        String location = created.getResponse().getHeader("Location");
        return UUID.fromString(location.substring("/api/v1/routes/".length()));
    }
}
