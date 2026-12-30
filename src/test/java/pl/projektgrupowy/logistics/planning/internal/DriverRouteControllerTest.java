package pl.projektgrupowy.logistics.planning.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwt;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pl.projektgrupowy.logistics.testsupport.WebSliceTest;

@WebSliceTest(DriverRouteController.class)
class DriverRouteControllerTest {

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private RouteAssignmentService routeAssignmentService;

    @Test
    void shouldReturnUnauthorized_whenRequestHasNoToken() {
        // when
        var result = mvc.get().uri("/api/v1/driver/routes");

        // then
        assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
        "dispatcher listing driver routes, dispatcher",
        "client listing driver routes, client",
        "token without app role, offline_access"
    })
    void shouldReturnForbidden_whenCallerIsNotDriver(String description, String role) {
        // when
        var result = mvc.get().uri("/api/v1/driver/routes").with(keycloakJwt("user-1", role));

        // then
        assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void shouldReturnAssignedRoutes_whenDriverListsOwnRoutes() {
        // given
        UUID routeId = UUID.fromString("8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11");
        UUID assignmentId = UUID.fromString("b6a0a5d4-c3f2-4c2b-9f8a-6c8c0f1a2b3c");
        RoutePlanResponse route = new RoutePlanResponse(
                routeId,
                "Gdansk-Warsaw delivery",
                RoutePlanStatus.ASSIGNED,
                Instant.parse("2026-12-10T08:30:00Z"),
                "Gdansk depot",
                "Warsaw warehouse",
                Instant.parse("2026-12-10T14:00:00Z"),
                Instant.parse("2026-12-10T08:00:00Z"),
                Instant.parse("2026-12-10T08:15:00Z"),
                List.of(
                        new RoutePointResponse(
                                UUID.fromString("a1a1a1a1-a1a1-4a1a-8a1a-a1a1a1a1a1a1"),
                                1,
                                RoutePointType.START,
                                "Gdansk depot",
                                new GeoPointDto(54.352, 18.6466),
                                null,
                                null,
                                null),
                        new RoutePointResponse(
                                UUID.fromString("c3c3c3c3-c3c3-4c3c-8c3c-c3c3c3c3c3c3"),
                                2,
                                RoutePointType.END,
                                "Warsaw warehouse",
                                new GeoPointDto(52.2297, 21.0122),
                                null,
                                null,
                                null)),
                null);
        UUID tripId = UUID.fromString("d4d4d4d4-d4d4-4d4d-8d4d-d4d4d4d4d4d4");
        when(routeAssignmentService.listForCurrentDriver())
                .thenReturn(new DriverAssignedRoutesResponse(
                        List.of(new DriverAssignedRouteItem(tripId, assignmentId, "PLANNED", route))));

        // when
        var result = mvc.get().uri("/api/v1/driver/routes").with(keycloakJwt("driver-1", "driver"));

        // then
        assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "items": [
                    {
                      "tripId": "d4d4d4d4-d4d4-4d4d-8d4d-d4d4d4d4d4d4",
                      "assignmentId": "b6a0a5d4-c3f2-4c2b-9f8a-6c8c0f1a2b3c",
                      "tripStatus": "PLANNED",
                      "route": {
                        "id": "8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11",
                        "name": "Gdansk-Warsaw delivery",
                        "status": "ASSIGNED",
                        "points": [
                          { "sequence": 1, "pointType": "START", "name": "Gdansk depot" },
                          { "sequence": 2, "pointType": "END", "name": "Warsaw warehouse" }
                        ]
                      }
                    }
                  ]
                }
                """);
    }
}
