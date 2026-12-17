package pl.projektgrupowy.logistics.planning.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwt;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.access.ParticipantResolver;
import pl.projektgrupowy.logistics.access.ParticipantRole;
import pl.projektgrupowy.logistics.testsupport.ApplicationIntegrationTest;

@ApplicationIntegrationTest
@AutoConfigureMockMvc
class RouteAssignmentIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private ParticipantResolver participantResolver;

    @Autowired
    private JdbcClient jdbcClient;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldListOnlyDriversAssignRouteAndReturnDriverScopedRoutes_whenDispatcherCreatesAndAssignsRoute() {
        // given: drivers and a non-driver client exist, and a dispatcher creates a route (provisioning dispatcher row)
        ParticipantId driverA =
                participantResolver.resolveOrCreate("driver-sub-a", "Jan Nowak", ParticipantRole.DRIVER);
        ParticipantId driverB =
                participantResolver.resolveOrCreate("driver-sub-b", "Piotr Zielinski", ParticipantRole.DRIVER);
        participantResolver.resolveOrCreate("client-sub-1", "Marek Wisniewski", ParticipantRole.CLIENT);
        UUID routeId = createRoute("Gdansk-Warsaw delivery", "dispatcher-sub-1");

        // when: dispatcher lists drivers AFTER creating a route
        var driversResult = mvc.get().uri("/api/v1/drivers").with(keycloakJwt("dispatcher-sub-1", "dispatcher"));

        // then: only DRIVER participants are returned (dispatcher and client are excluded)
        assertThat(driversResult)
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.length()")
                .isEqualTo(2);
        assertThat(driversResult).bodyJson().isLenientlyEqualTo("""
                [
                  { "id": "%s", "displayName": "Jan Nowak" },
                  { "id": "%s", "displayName": "Piotr Zielinski" }
                ]
                """.formatted(driverA.value(), driverB.value()));

        // when: dispatcher assigns route to driver A
        var assignResult = mvc.post()
                .uri("/api/v1/routes/{routeId}/assignments", routeId)
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        { "driverParticipantId": "%s" }
                        """.formatted(driverA.value()))
                .exchange();

        // then: 201 Created and DB reflects ASSIGNED status, active assignment row, and planned trip execution
        UUID persistedTripId = jdbcClient
                .sql("SELECT id FROM trip_execution")
                .query(UUID.class)
                .single();
        assertThat(assignResult).hasStatus(HttpStatus.CREATED).bodyJson().isLenientlyEqualTo("""
                {
                  "routeId": "%s",
                  "driverParticipantId": "%s",
                  "tripId": "%s"
                }
                """.formatted(
                        routeId, driverA.value(), persistedTripId));

        String persistedStatus = jdbcClient
                .sql("SELECT status FROM route_plan WHERE id = :id")
                .param("id", routeId)
                .query(String.class)
                .single();
        assertThat(persistedStatus).isEqualTo("ASSIGNED");

        // when: assigning the already-assigned route again
        var duplicateAssign = mvc.post()
                .uri("/api/v1/routes/{routeId}/assignments", routeId)
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        { "driverParticipantId": "%s" }
                        """.formatted(driverB.value()));

        // then: 409 Conflict
        assertThat(duplicateAssign)
                .hasStatus(HttpStatus.CONFLICT)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 409,
                          "code": "ROUTE_PLAN_CONFLICT"
                        }
                        """);

        // when: driver A lists their assigned routes
        var driverARoutes = mvc.get().uri("/api/v1/driver/routes").with(keycloakJwt("driver-sub-a", "driver"));

        // then: driver A receives the assigned route with populated tripId, ordered points, and planned times
        assertThat(driverARoutes).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "items": [
                    {
                      "tripId": "%s",
                      "route": {
                        "id": "%s",
                        "name": "Gdansk-Warsaw delivery",
                        "status": "ASSIGNED",
                        "plannedStartAt": "2026-12-10T08:30:00Z",
                        "startPointName": "Gdansk depot",
                        "endPointName": "Warsaw warehouse",
                        "points": [
                          { "sequence": 1, "pointType": "START", "name": "Gdansk depot" },
                          { "sequence": 2, "pointType": "STOP", "name": "Lodz warehouse", "stopType": "UNLOADING", "plannedDurationSeconds": 1800 },
                          { "sequence": 3, "pointType": "END", "name": "Warsaw warehouse" }
                        ]
                      }
                    }
                  ]
                }
                """.formatted(persistedTripId, routeId));
    }

    @Test
    void shouldRejectAssigningDispatcherParticipantWithNotFound_whenTargetParticipantIsNotDriver() {
        // given
        ParticipantId dispatcher =
                participantResolver.resolveOrCreate("dispatcher-sub-1", "Anna Kowalska", ParticipantRole.DISPATCHER);
        UUID routeId = createRoute("Route for non-driver test", "dispatcher-sub-1");

        // when
        var result = mvc.post()
                .uri("/api/v1/routes/{routeId}/assignments", routeId)
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        { "driverParticipantId": "%s" }
                        """.formatted(dispatcher.value()));

        // then
        assertThat(result)
                .hasStatus(HttpStatus.NOT_FOUND)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 404,
                          "code": "DRIVER_NOT_FOUND"
                        }
                        """);
    }

    @Test
    void shouldIsolateDriverRoutesAcrossDrivers_whenMultipleDriversHaveAssignments() {
        // given
        ParticipantId driverA = participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
        ParticipantId driverB = participantResolver.resolveOrCreate("driver-sub-b", "Driver B", ParticipantRole.DRIVER);
        UUID routeA = createRoute("Route for Driver A", "dispatcher-sub-1");
        UUID routeB = createRoute("Route for Driver B", "dispatcher-sub-1");

        assignRoute(routeA, driverA.value());
        assignRoute(routeB, driverB.value());

        // when
        var driverARoutes = mvc.get().uri("/api/v1/driver/routes").with(keycloakJwt("driver-sub-a", "driver"));
        var driverBRoutes = mvc.get().uri("/api/v1/driver/routes").with(keycloakJwt("driver-sub-b", "driver"));
        var unassignedDriverRoutes = mvc.get().uri("/api/v1/driver/routes").with(keycloakJwt("driver-sub-c", "driver"));
        var driverBFetchingRouteA =
                mvc.get().uri("/api/v1/routes/{routeId}", routeA).with(keycloakJwt("driver-sub-b", "driver"));

        // then: each driver only sees their own assigned route
        assertThat(driverARoutes)
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.items.length()")
                .isEqualTo(1);
        assertThat(driverARoutes)
                .bodyJson()
                .extractingPath("$.items[0].route.id")
                .isEqualTo(routeA.toString());

        assertThat(driverBRoutes)
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.items.length()")
                .isEqualTo(1);
        assertThat(driverBRoutes)
                .bodyJson()
                .extractingPath("$.items[0].route.id")
                .isEqualTo(routeB.toString());

        assertThat(unassignedDriverRoutes)
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.items.length()")
                .isEqualTo(0);

        // then: driver B cannot access driver A's route via the dispatcher route detail endpoint
        assertThat(driverBFetchingRouteA).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void shouldReturnNotFound_whenAssigningUnknownDriverToDraftRoute() {
        // given
        UUID routeId = createRoute("Unassigned route", "dispatcher-sub-1");
        UUID unknownDriverId = UUID.randomUUID();

        // when
        var result = mvc.post()
                .uri("/api/v1/routes/{routeId}/assignments", routeId)
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        { "driverParticipantId": "%s" }
                        """.formatted(unknownDriverId));

        // then
        assertThat(result)
                .hasStatus(HttpStatus.NOT_FOUND)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 404,
                          "code": "DRIVER_NOT_FOUND"
                        }
                        """);
    }

    @Test
    void shouldExcludeRevokedAssignments_whenDriverListsAssignedRoutes() {
        // given
        ParticipantId driverA = participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
        UUID routeId = createRoute("Revoked route", "dispatcher-sub-1");
        assignRoute(routeId, driverA.value());

        jdbcClient
                .sql("UPDATE route_assignment SET revoked_at = CURRENT_TIMESTAMP WHERE route_plan_id = :routeId")
                .param("routeId", routeId)
                .update();

        // when
        var result = mvc.get().uri("/api/v1/driver/routes").with(keycloakJwt("driver-sub-a", "driver"));

        // then
        assertThat(result)
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.items.length()")
                .isEqualTo(0);
    }

    private UUID createRoute(String name, String dispatcherSubject) {
        String payload = """
                {
                  "name": "%s",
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
                """.formatted(name);

        var created = mvc.post()
                .uri("/api/v1/routes")
                .with(keycloakJwt(dispatcherSubject, "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload)
                .exchange();
        assertThat(created).hasStatus(HttpStatus.CREATED);
        String location = created.getResponse().getHeader("Location");
        return UUID.fromString(location.substring("/api/v1/routes/".length()));
    }

    private void assignRoute(UUID routeId, UUID driverParticipantId) {
        var assigned = mvc.post()
                .uri("/api/v1/routes/{routeId}/assignments", routeId)
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        { "driverParticipantId": "%s" }
                        """.formatted(driverParticipantId))
                .exchange();
        assertThat(assigned).hasStatus(HttpStatus.CREATED);
    }
}
