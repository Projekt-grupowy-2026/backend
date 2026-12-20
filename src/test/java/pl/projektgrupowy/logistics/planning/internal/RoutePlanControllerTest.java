package pl.projektgrupowy.logistics.planning.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwt;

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
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pl.projektgrupowy.logistics.testsupport.WebSliceTest;

@WebSliceTest(RoutePlanController.class)
class RoutePlanControllerTest {

    private static final UUID ROUTE_ID = UUID.fromString("8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11");
    private static final String VALID_REQUEST_JSON = """
            {
              "name": "Gdansk-Warsaw delivery",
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
            """;

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private RoutePlanService routePlanService;

    private static RoutePlanResponse sampleResponse() {
        return new RoutePlanResponse(
                ROUTE_ID,
                "Gdansk-Warsaw delivery",
                RoutePlanStatus.DRAFT,
                Instant.parse("2026-12-10T08:30:00Z"),
                "Gdansk depot",
                "Warsaw warehouse",
                Instant.parse("2026-12-10T14:00:00Z"),
                Instant.parse("2026-12-10T08:00:00Z"),
                Instant.parse("2026-12-10T08:00:00Z"),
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
                                UUID.fromString("b2b2b2b2-b2b2-4b2b-8b2b-b2b2b2b2b2b2"),
                                2,
                                RoutePointType.STOP,
                                "Lodz warehouse",
                                new GeoPointDto(51.7592, 19.455),
                                StopType.UNLOADING,
                                1800,
                                null),
                        new RoutePointResponse(
                                UUID.fromString("c3c3c3c3-c3c3-4c3c-8c3c-c3c3c3c3c3c3"),
                                3,
                                RoutePointType.END,
                                "Warsaw warehouse",
                                new GeoPointDto(52.2297, 21.0122),
                                null,
                                null,
                                null)),
                null);
    }

    @Nested
    class Authorization {

        @ParameterizedTest(name = "{0}")
        @CsvSource({
            "GET list without token, GET, /api/v1/routes",
            "POST create without token, POST, /api/v1/routes",
            "GET by id without token, GET, /api/v1/routes/8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11",
            "PUT update without token, PUT, /api/v1/routes/8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11",
            "DELETE without token, DELETE, /api/v1/routes/8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11"
        })
        void shouldReturnUnauthorized_whenRequestHasNoToken(String description, HttpMethod method, String uri) {
            // when
            var request = mvc.method(method).uri(uri);
            if (method == HttpMethod.POST || method == HttpMethod.PUT) {
                request = request.contentType(MediaType.APPLICATION_JSON).content(VALID_REQUEST_JSON);
            }
            var result = request.exchange();

            // then
            assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({
            "driver listing routes, driver, GET, /api/v1/routes",
            "client listing routes, client, GET, /api/v1/routes",
            "driver creating route, driver, POST, /api/v1/routes",
            "client creating route, client, POST, /api/v1/routes",
            "driver fetching route, driver, GET, /api/v1/routes/8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11",
            "client fetching route, client, GET, /api/v1/routes/8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11",
            "driver updating route, driver, PUT, /api/v1/routes/8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11",
            "client updating route, client, PUT, /api/v1/routes/8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11",
            "driver deleting route, driver, DELETE, /api/v1/routes/8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11",
            "client deleting route, client, DELETE, /api/v1/routes/8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11",
            "token without app role, offline_access, POST, /api/v1/routes"
        })
        void shouldReturnForbidden_whenCallerIsNotDispatcher(
                String description, String role, HttpMethod method, String uri) {
            // when
            var request = mvc.method(method).uri(uri).with(keycloakJwt("user-1", role));
            if (method == HttpMethod.POST || method == HttpMethod.PUT) {
                request = request.contentType(MediaType.APPLICATION_JSON).content(VALID_REQUEST_JSON);
            }
            var result = request.exchange();

            // then
            assertThat(result).hasStatus(HttpStatus.FORBIDDEN);
        }
    }

    @Nested
    class DispatcherCrud {

        @Test
        void shouldCreateRoutePlanAndReturnLocationHeader_whenDispatcherSubmitsValidPayload() {
            // given
            when(routePlanService.create(any(RoutePlanRequest.class))).thenReturn(sampleResponse());

            // when
            var result = mvc.post()
                    .uri("/api/v1/routes")
                    .with(keycloakJwt("dispatcher-1", "dispatcher"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_REQUEST_JSON);

            // then
            assertThat(result)
                    .hasStatus(HttpStatus.CREATED)
                    .hasHeader("Location", "/api/v1/routes/" + ROUTE_ID)
                    .bodyJson()
                    .isLenientlyEqualTo("""
                            {
                              "id": "8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11",
                              "name": "Gdansk-Warsaw delivery",
                              "status": "DRAFT",
                              "startPointName": "Gdansk depot",
                              "endPointName": "Warsaw warehouse",
                              "points": [
                                { "sequence": 1, "pointType": "START", "name": "Gdansk depot" },
                                { "sequence": 2, "pointType": "STOP", "name": "Lodz warehouse", "stopType": "UNLOADING", "plannedDurationSeconds": 1800 },
                                { "sequence": 3, "pointType": "END", "name": "Warsaw warehouse" }
                              ]
                            }
                            """);
        }

        @Test
        void shouldReturnPaginatedRoutePlans_whenDispatcherListsRoutes() {
            // given
            when(routePlanService.list(0, 20))
                    .thenReturn(new RoutePlanPageResponse(List.of(sampleResponse()), 0, 20, 1));

            // when
            var result = mvc.get().uri("/api/v1/routes").with(keycloakJwt("dispatcher-1", "dispatcher"));

            // then
            assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                    {
                      "page": 0,
                      "size": 20,
                      "totalItems": 1,
                      "items": [
                        { "id": "8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11", "status": "DRAFT" }
                      ]
                    }
                    """);
        }

        @Test
        void shouldReturnRoutePlan_whenDispatcherFetchesById() {
            // given
            when(routePlanService.getById(ROUTE_ID)).thenReturn(sampleResponse());

            // when
            var result =
                    mvc.get().uri("/api/v1/routes/{routeId}", ROUTE_ID).with(keycloakJwt("dispatcher-1", "dispatcher"));

            // then
            assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                    {
                      "id": "8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11",
                      "name": "Gdansk-Warsaw delivery"
                    }
                    """);
        }

        @Test
        void shouldUpdateRoutePlan_whenDispatcherReplacesDraftRoute() {
            // given
            when(routePlanService.update(eq(ROUTE_ID), any(RoutePlanRequest.class)))
                    .thenReturn(sampleResponse());

            // when
            var result = mvc.put()
                    .uri("/api/v1/routes/{routeId}", ROUTE_ID)
                    .with(keycloakJwt("dispatcher-1", "dispatcher"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_REQUEST_JSON);

            // then
            assertThat(result).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                    {
                      "id": "8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11",
                      "status": "DRAFT"
                    }
                    """);
        }

        @Test
        void shouldReturnNoContent_whenDispatcherDeletesDraftRoute() {
            // given
            doNothing().when(routePlanService).delete(ROUTE_ID);

            // when
            var result = mvc.delete()
                    .uri("/api/v1/routes/{routeId}", ROUTE_ID)
                    .with(keycloakJwt("dispatcher-1", "dispatcher"));

            // then
            assertThat(result).hasStatus(HttpStatus.NO_CONTENT).bodyText().isEmpty();
        }
    }

    @Nested
    class ValidationAndErrorResponses {

        @ParameterizedTest(name = "{0}")
        @MethodSource("pl.projektgrupowy.logistics.planning.internal.RoutePlanControllerTest#invalidCreatePayloads")
        void shouldReturnProblemDetailBadRequest_whenPayloadFailsBeanValidation(String description, String payload) {
            // when
            var result = mvc.post()
                    .uri("/api/v1/routes")
                    .with(keycloakJwt("dispatcher-1", "dispatcher"))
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
        }

        @Test
        void shouldReturnProblemDetailUnprocessableContent_whenDomainValidationFails() {
            // given
            when(routePlanService.create(any(RoutePlanRequest.class)))
                    .thenThrow(new InvalidRoutePlanException(
                            "Invalid route plan",
                            List.of(new InvalidRoutePlanException.FieldValidationError(
                                    "points[0].pointType", "First route point must have type START"))));

            // when
            var result = mvc.post()
                    .uri("/api/v1/routes")
                    .with(keycloakJwt("dispatcher-1", "dispatcher"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(VALID_REQUEST_JSON);

            // then
            assertThat(result)
                    .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                    .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                    .bodyJson()
                    .isLenientlyEqualTo("""
                            {
                              "status": 422,
                              "code": "INVALID_ROUTE_PLAN",
                              "errors": [
                                { "field": "points[0].pointType", "message": "First route point must have type START" }
                              ]
                            }
                            """);
        }

        @Test
        void shouldReturnProblemDetailNotFound_whenRouteDoesNotExist() {
            // given
            when(routePlanService.getById(ROUTE_ID)).thenThrow(new RoutePlanNotFoundException(ROUTE_ID));

            // when
            var result =
                    mvc.get().uri("/api/v1/routes/{routeId}", ROUTE_ID).with(keycloakJwt("dispatcher-1", "dispatcher"));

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
        void shouldReturnProblemDetailConflict_whenDeletingAssignedRoute() {
            // given
            doThrow(new RoutePlanConflictException("Assigned"))
                    .when(routePlanService)
                    .delete(ROUTE_ID);

            // when
            var result = mvc.delete()
                    .uri("/api/v1/routes/{routeId}", ROUTE_ID)
                    .with(keycloakJwt("dispatcher-1", "dispatcher"));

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

    static Stream<Arguments> invalidCreatePayloads() {
        return Stream.of(
                Arguments.of("empty points array", """
                        {
                          "name": "Empty route",
                          "points": []
                        }
                        """),
                Arguments.of("single point", """
                        {
                          "name": "One point",
                          "points": [
                            { "pointType": "START", "name": "A", "location": { "latitude": 54.0, "longitude": 18.0 } }
                          ]
                        }
                        """),
                Arguments.of("out of bounds latitude", """
                        {
                          "name": "Bad lat",
                          "points": [
                            { "pointType": "START", "name": "A", "location": { "latitude": 95.0, "longitude": 18.0 } },
                            { "pointType": "END", "name": "B", "location": { "latitude": 52.0, "longitude": 21.0 } }
                          ]
                        }
                        """),
                Arguments.of("negative stop duration", """
                        {
                          "name": "Negative stop",
                          "points": [
                            { "pointType": "START", "name": "A", "location": { "latitude": 54.0, "longitude": 18.0 } },
                            { "pointType": "STOP", "name": "S", "location": { "latitude": 53.0, "longitude": 19.0 }, "stopType": "UNLOADING", "plannedDurationSeconds": -10 },
                            { "pointType": "END", "name": "B", "location": { "latitude": 52.0, "longitude": 21.0 } }
                          ]
                        }
                        """));
    }
}
