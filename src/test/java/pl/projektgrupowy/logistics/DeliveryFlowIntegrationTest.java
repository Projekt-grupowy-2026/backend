package pl.projektgrupowy.logistics;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwtWithProfile;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pl.projektgrupowy.logistics.testsupport.ApplicationIntegrationTest;

@ApplicationIntegrationTest
@AutoConfigureMockMvc
class DeliveryFlowIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldProvisionParticipantsFromJwtAndCompleteFullDeliveryFlow_whenNoManualProvisioningIsPerformed() {
        // given: driver1 and dispatcher1 authenticate via JWT with no pre-seeded participant rows
        var driverJwt = keycloakJwtWithProfile("driver1-sub", "Jan Kowalski", "driver1", "driver");
        var dispatcherJwt = keycloakJwtWithProfile("dispatcher1-sub", "Anna Nowak", "dispatcher1", "dispatcher");

        // when: driver1 calls GET /api/v1/me (triggers automatic participant provisioning)
        var meResult = mvc.get().uri("/api/v1/me").with(driverJwt).exchange();

        // then: /api/v1/me returns subject and roles matching the OpenAPI contract
        assertThat(meResult).hasStatusOk().bodyJson().isStrictlyEqualTo("""
                {
                  "subject": "driver1-sub",
                  "roles": ["DRIVER"]
                }
                """);

        // when: dispatcher1 lists drivers
        var driversResult = mvc.get().uri("/api/v1/drivers").with(dispatcherJwt).exchange();

        // then: driver1 is visible with real displayName from JWT
        assertThat(driversResult)
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$[0].displayName")
                .isEqualTo("Jan Kowalski");
        String driverParticipantId = assertThat(driversResult)
                .bodyJson()
                .extractingPath("$[0].id")
                .asString()
                .actual();

        // when: dispatcher1 creates a route plan
        var createRouteResult = mvc.post()
                .uri("/api/v1/routes")
                .with(dispatcherJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {
                          "name": "Gdansk-Warsaw E2E",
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
                        """)
                .exchange();

        assertThat(createRouteResult).hasStatus(HttpStatus.CREATED);
        String routeId = assertThat(createRouteResult)
                .bodyJson()
                .extractingPath("$.id")
                .asString()
                .actual();

        // when: dispatcher1 assigns the route to driver1
        var assignResult = mvc.post()
                .uri("/api/v1/routes/{routeId}/assignments", routeId)
                .with(dispatcherJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        { "driverParticipantId": "%s" }
                        """.formatted(driverParticipantId))
                .exchange();

        assertThat(assignResult).hasStatus(HttpStatus.CREATED);
        String tripId = assertThat(assignResult)
                .bodyJson()
                .extractingPath("$.tripId")
                .asString()
                .actual();

        // when: driver1 starts the trip, completes its step, and finishes the trip
        var startResult = mvc.post()
                .uri("/api/v1/trips/{tripId}/start", tripId)
                .with(driverJwt)
                .exchange();
        assertThat(startResult)
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.status")
                .isEqualTo("IN_PROGRESS");

        var detailsResult =
                mvc.get().uri("/api/v1/trips/{tripId}", tripId).with(driverJwt).exchange();
        assertThat(detailsResult).hasStatusOk();
        String stepId = assertThat(detailsResult)
                .bodyJson()
                .extractingPath("$.steps[0].execution.stepId")
                .asString()
                .actual();

        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/steps/{stepId}/start", tripId, stepId)
                        .with(driverJwt)
                        .exchange())
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.status")
                .isEqualTo("IN_PROGRESS");
        assertThat(mvc.post()
                        .uri("/api/v1/trips/{tripId}/steps/{stepId}/finish", tripId, stepId)
                        .with(driverJwt)
                        .exchange())
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.status")
                .isEqualTo("COMPLETED");

        var finishResult = mvc.post()
                .uri("/api/v1/trips/{tripId}/finish", tripId)
                .with(driverJwt)
                .exchange();
        assertThat(finishResult)
                .hasStatusOk()
                .bodyJson()
                .extractingPath("$.status")
                .isEqualTo("COMPLETED");

        // when: dispatcher1 lists trips
        var tripsResult = mvc.get().uri("/api/v1/trips").with(dispatcherJwt).exchange();

        // then: dispatcher1 sees the completed trip
        assertThat(tripsResult).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "items": [
                    {
                      "id": "%s",
                      "routePlanId": "%s",
                      "status": "COMPLETED"
                    }
                  ]
                }
                """.formatted(tripId, routeId));
        assertThat(tripsResult)
                .bodyJson()
                .extractingPath("$.items[0].completedAt")
                .isNotNull();
    }
}
