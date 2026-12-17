package pl.projektgrupowy.logistics.planning.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwt;

import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pl.projektgrupowy.logistics.access.ParticipantId;
import pl.projektgrupowy.logistics.access.ParticipantResolver;
import pl.projektgrupowy.logistics.access.ParticipantRole;
import pl.projektgrupowy.logistics.testsupport.ApplicationIntegrationTest;

@ApplicationIntegrationTest
@AutoConfigureMockMvc
class PlanningAccessIsolationIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private ParticipantResolver participantResolver;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Nested
    class DriverIsolation {

        @Test
        void shouldReturnOnlyOwnAssignedRouteAndEmptyForUnassignedDriver_whenDriversListAssignedRoutes() {
            // given
            ParticipantId driverA =
                    participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
            ParticipantId driverB =
                    participantResolver.resolveOrCreate("driver-sub-b", "Driver B", ParticipantRole.DRIVER);
            participantResolver.resolveOrCreate("driver-sub-c", "Driver C", ParticipantRole.DRIVER);
            UUID routeA = createRoute("Route A");
            UUID routeB = createRoute("Route B");
            assignRoute(routeA, driverA.value());
            assignRoute(routeB, driverB.value());

            // when
            var driverARoutes = mvc.get().uri("/api/v1/driver/routes").with(keycloakJwt("driver-sub-a", "driver"));
            var driverBRoutes = mvc.get().uri("/api/v1/driver/routes").with(keycloakJwt("driver-sub-b", "driver"));
            var driverCRoutes = mvc.get().uri("/api/v1/driver/routes").with(keycloakJwt("driver-sub-c", "driver"));

            // then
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

            assertThat(driverCRoutes)
                    .hasStatusOk()
                    .bodyJson()
                    .extractingPath("$.items.length()")
                    .isEqualTo(0);
        }

        @Test
        void shouldDenyReadingUpdatingDeletingAndAssigningAnotherDriversRoute_whenDriverCallsDispatcherEndpoints() {
            // given
            ParticipantId driverA =
                    participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
            ParticipantId driverB =
                    participantResolver.resolveOrCreate("driver-sub-b", "Driver B", ParticipantRole.DRIVER);
            UUID routeA = createRoute("Route A");
            UUID routeB = createRoute("Route B");
            assignRoute(routeA, driverA.value());
            assignRoute(routeB, driverB.value());

            // when
            var listRoutes = mvc.get().uri("/api/v1/routes").with(keycloakJwt("driver-sub-a", "driver"));
            var createRouteAttempt = mvc.post()
                    .uri("/api/v1/routes")
                    .with(keycloakJwt("driver-sub-a", "driver"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(routePayload("Unauthorized route"));
            var getRouteB =
                    mvc.get().uri("/api/v1/routes/{routeId}", routeB).with(keycloakJwt("driver-sub-a", "driver"));
            var updateRouteB = mvc.put()
                    .uri("/api/v1/routes/{routeId}", routeB)
                    .with(keycloakJwt("driver-sub-a", "driver"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(routePayload("Tampered route B"));
            var deleteRouteB =
                    mvc.delete().uri("/api/v1/routes/{routeId}", routeB).with(keycloakJwt("driver-sub-a", "driver"));
            var assignRouteB = mvc.post()
                    .uri("/api/v1/routes/{routeId}/assignments", routeB)
                    .with(keycloakJwt("driver-sub-a", "driver"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            { "driverParticipantId": "%s" }
                            """.formatted(driverA.value()));
            var listDrivers = mvc.get().uri("/api/v1/drivers").with(keycloakJwt("driver-sub-a", "driver"));

            // then
            assertThat(listRoutes).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(createRouteAttempt).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(getRouteB).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(updateRouteB).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(deleteRouteB).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(assignRouteB).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(listDrivers).hasStatus(HttpStatus.FORBIDDEN);
        }

        // TODO(#13): verify a driver cannot submit GPS telemetry or trip lifecycle events for another driver's trip.
    }

    @Nested
    class ClientIsolation {

        @ParameterizedTest(name = "{0}")
        @CsvSource({"client A, client-sub-a", "client B, client-sub-b"})
        void shouldDenyAllDispatcherAndDriverEndpoints_whenClientsAttemptAccess(
                String description, String clientSubject) {
            // given
            ParticipantId driverA =
                    participantResolver.resolveOrCreate("driver-sub-a", "Driver A", ParticipantRole.DRIVER);
            participantResolver.resolveOrCreate("client-sub-a", "Client A", ParticipantRole.CLIENT);
            participantResolver.resolveOrCreate("client-sub-b", "Client B", ParticipantRole.CLIENT);
            UUID routeId = createRoute("Assigned route");
            assignRoute(routeId, driverA.value());

            // when
            var listRoutes = mvc.get().uri("/api/v1/routes").with(keycloakJwt(clientSubject, "client"));
            var createRouteAttempt = mvc.post()
                    .uri("/api/v1/routes")
                    .with(keycloakJwt(clientSubject, "client"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(routePayload("Client route"));
            var getRoute =
                    mvc.get().uri("/api/v1/routes/{routeId}", routeId).with(keycloakJwt(clientSubject, "client"));
            var updateRoute = mvc.put()
                    .uri("/api/v1/routes/{routeId}", routeId)
                    .with(keycloakJwt(clientSubject, "client"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(routePayload("Client updated route"));
            var deleteRoute =
                    mvc.delete().uri("/api/v1/routes/{routeId}", routeId).with(keycloakJwt(clientSubject, "client"));
            var assignDriver = mvc.post()
                    .uri("/api/v1/routes/{routeId}/assignments", routeId)
                    .with(keycloakJwt(clientSubject, "client"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            { "driverParticipantId": "%s" }
                            """.formatted(driverA.value()));
            var listDrivers = mvc.get().uri("/api/v1/drivers").with(keycloakJwt(clientSubject, "client"));
            var driverRoutes = mvc.get().uri("/api/v1/driver/routes").with(keycloakJwt(clientSubject, "client"));

            // then
            assertThat(listRoutes).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(createRouteAttempt).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(getRoute).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(updateRoute).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(deleteRoute).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(assignDriver).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(listDrivers).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(driverRoutes).hasStatus(HttpStatus.FORBIDDEN);
        }

        @Test
        void shouldReturnOnlyOwnIdentity_whenClientsCallCurrentParticipantEndpoint() {
            // when
            var clientAResponse = mvc.get().uri("/api/v1/me").with(keycloakJwt("client-sub-a", "client"));
            var clientBResponse = mvc.get().uri("/api/v1/me").with(keycloakJwt("client-sub-b", "client"));

            // then
            assertThat(clientAResponse).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                    {
                      "subject": "client-sub-a",
                      "roles": ["CLIENT"]
                    }
                    """);
            assertThat(clientBResponse).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                    {
                      "subject": "client-sub-b",
                      "roles": ["CLIENT"]
                    }
                    """);
        }

        // TODO(#13): verify client A cannot read client B's delivery or trip status once tracking endpoints land.
        // TODO(#15): verify client A cannot read client B's live location or location history once tracking endpoints
        // land.
    }

    private UUID createRoute(String name) {
        var created = mvc.post()
                .uri("/api/v1/routes")
                .with(keycloakJwt("dispatcher-sub-1", "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(routePayload(name))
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

    private static String routePayload(String name) {
        return """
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
                      "pointType": "END",
                      "name": "Warsaw warehouse",
                      "location": { "latitude": 52.2297, "longitude": 21.0122 }
                    }
                  ]
                }
                """.formatted(name);
    }
}
