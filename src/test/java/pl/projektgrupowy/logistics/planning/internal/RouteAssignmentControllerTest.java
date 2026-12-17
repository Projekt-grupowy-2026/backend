package pl.projektgrupowy.logistics.planning.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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

@WebSliceTest(RouteAssignmentController.class)
class RouteAssignmentControllerTest {

    private static final UUID ROUTE_ID = UUID.fromString("8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11");
    private static final UUID DRIVER_ID = UUID.fromString("7ad5bb8c-55f8-44b2-8a3d-1d3e2e7e5d10");
    private static final UUID ASSIGNMENT_ID = UUID.fromString("b6a0a5d4-c3f2-4c2b-9f8a-6c8c0f1a2b3c");
    private static final String VALID_REQUEST_JSON = """
            {
              "driverParticipantId": "7ad5bb8c-55f8-44b2-8a3d-1d3e2e7e5d10"
            }
            """;

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private RouteAssignmentService routeAssignmentService;

    @Nested
    class Authorization {

        @Test
        void shouldReturnUnauthorized_whenRequestHasNoToken() {
            // when
            var result = mvc.post()
                    .uri("/api/v1/routes/{routeId}/assignments", ROUTE_ID)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_REQUEST_JSON);

            // then
            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
            "driver assigning route, driver",
            "client assigning route, client",
            "token without app role, offline_access"
        })
        void shouldReturnForbidden_whenCallerIsNotDispatcher(String description, String role) {
            // when
            var result = mvc.post()
                    .uri("/api/v1/routes/{routeId}/assignments", ROUTE_ID)
                    .with(keycloakJwt("user-1", role))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_REQUEST_JSON);

            // then
            assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        }
    }

    @Nested
    class Assignment {

        @Test
        void shouldReturnCreatedAssignment_whenDispatcherAssignsDriver() {
            // given
            when(routeAssignmentService.assignDriver(eq(ROUTE_ID), any(AssignDriverRequest.class)))
                    .thenReturn(new RouteAssignmentResponse(
                            ASSIGNMENT_ID, ROUTE_ID, DRIVER_ID, null, Instant.parse("2026-12-10T08:15:00Z")));

            // when
            var result = mvc.post()
                    .uri("/api/v1/routes/{routeId}/assignments", ROUTE_ID)
                    .with(keycloakJwt("dispatcher-1", "dispatcher"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_REQUEST_JSON);

            // then
            assertThat(result).hasStatus(HttpStatus.CREATED).bodyJson().isLenientlyEqualTo("""
                    {
                      "id": "b6a0a5d4-c3f2-4c2b-9f8a-6c8c0f1a2b3c",
                      "routeId": "8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11",
                      "driverParticipantId": "7ad5bb8c-55f8-44b2-8a3d-1d3e2e7e5d10",
                      "tripId": null,
                      "assignedAt": "2026-12-10T08:15:00Z"
                    }
                    """);
        }

        @Test
        void shouldReturnProblemDetailBadRequest_whenDriverParticipantIdIsMissing() {
            // when
            var result = mvc.post()
                    .uri("/api/v1/routes/{routeId}/assignments", ROUTE_ID)
                    .with(keycloakJwt("dispatcher-1", "dispatcher"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{}");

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
        }

        @Test
        void shouldReturnProblemDetailNotFound_whenRoutePlanDoesNotExist() {
            // given
            when(routeAssignmentService.assignDriver(eq(ROUTE_ID), any(AssignDriverRequest.class)))
                    .thenThrow(new RoutePlanNotFoundException(ROUTE_ID));

            // when
            var result = mvc.post()
                    .uri("/api/v1/routes/{routeId}/assignments", ROUTE_ID)
                    .with(keycloakJwt("dispatcher-1", "dispatcher"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_REQUEST_JSON);

            // then
            assertThat(result)
                    .hasStatus(HttpStatus.NOT_FOUND)
                    .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                    .bodyJson()
                    .isLenientlyEqualTo("""
                            {
                              "status": 404,
                              "code": "ROUTE_PLAN_NOT_FOUND"
                            }
                            """);
        }

        @Test
        void shouldReturnProblemDetailNotFound_whenDriverDoesNotExist() {
            // given
            when(routeAssignmentService.assignDriver(eq(ROUTE_ID), any(AssignDriverRequest.class)))
                    .thenThrow(new DriverNotFoundException(DRIVER_ID));

            // when
            var result = mvc.post()
                    .uri("/api/v1/routes/{routeId}/assignments", ROUTE_ID)
                    .with(keycloakJwt("dispatcher-1", "dispatcher"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_REQUEST_JSON);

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
        void shouldReturnProblemDetailConflict_whenRoutePlanIsAlreadyAssigned() {
            // given
            when(routeAssignmentService.assignDriver(eq(ROUTE_ID), any(AssignDriverRequest.class)))
                    .thenThrow(new RoutePlanConflictException("Already assigned"));

            // when
            var result = mvc.post()
                    .uri("/api/v1/routes/{routeId}/assignments", ROUTE_ID)
                    .with(keycloakJwt("dispatcher-1", "dispatcher"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_REQUEST_JSON);

            // then
            assertThat(result)
                    .hasStatus(HttpStatus.CONFLICT)
                    .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                    .bodyJson()
                    .isLenientlyEqualTo("""
                            {
                              "status": 409,
                              "code": "ROUTE_PLAN_CONFLICT"
                            }
                            """);
        }
    }
}
