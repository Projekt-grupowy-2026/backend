package pl.projektgrupowy.logistics.planning.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwt;

import com.jayway.jsonpath.JsonPath;
import java.io.UncheckedIOException;
import java.io.UnsupportedEncodingException;
import java.math.BigDecimal;
import java.util.List;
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
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import pl.projektgrupowy.logistics.testsupport.ApplicationIntegrationTest;

@ApplicationIntegrationTest
@AutoConfigureMockMvc
class RoutePlanIntegrationTest {

    @Autowired
    private MockMvcTester mvc;

    @Autowired
    private JdbcClient jdbcClient;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldPersistOrderedSegmentsAndStopsWithPostgisGeographies_whenCreatingFetchingUpdatingAndDeletingRoutePlan() {
        // given
        String createPayload = """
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
                      "name": "Torun hub",
                      "location": { "latitude": 53.0138, "longitude": 18.5984 },
                      "stopType": "LOADING",
                      "plannedDurationSeconds": 900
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

        // when: create
        var createResult = mvc.post()
                .uri("/api/v1/routes")
                .with(keycloakJwt("dispatcher-subject-1", "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(createPayload)
                .exchange();

        // then: 201 with Location and ordered points
        assertThat(createResult).hasStatus(HttpStatus.CREATED);
        String location = createResult.getResponse().getHeader("Location");
        assertThat(location).startsWith("/api/v1/routes/");
        UUID routeId = UUID.fromString(location.substring("/api/v1/routes/".length()));

        assertThat(createResult).bodyJson().isLenientlyEqualTo("""
                {
                  "name": "Gdansk-Warsaw delivery",
                  "status": "DRAFT",
                  "startPointName": "Gdansk depot",
                  "endPointName": "Warsaw warehouse",
                  "points": [
                    { "sequence": 1, "pointType": "START", "name": "Gdansk depot", "location": { "latitude": 54.352, "longitude": 18.6466 } },
                    { "sequence": 2, "pointType": "STOP", "name": "Torun hub", "stopType": "LOADING", "plannedDurationSeconds": 900 },
                    { "sequence": 3, "pointType": "STOP", "name": "Lodz warehouse", "stopType": "UNLOADING", "plannedDurationSeconds": 1800 },
                    { "sequence": 4, "pointType": "END", "name": "Warsaw warehouse", "location": { "latitude": 52.2297, "longitude": 21.0122 } }
                  ]
                }
                """);

        assertThat(createResult)
                .bodyJson()
                .extractingPath("$.points[0].plannedArrivalAt")
                .isNull();
        String body = responseBody(createResult);
        List<String> arrivals = JsonPath.read(body, "$.points[1:].plannedArrivalAt");
        assertThat(arrivals).hasSize(3).doesNotContainNull().isSorted();
        assertThat(arrivals.getLast()).isEqualTo(JsonPath.<String>read(body, "$.plannedEndAt"));

        // then: verify exact DB step ordering (SEGMENT, STOP, SEGMENT, STOP, SEGMENT) and PostGIS geography round-trip
        List<String> stepTypesInOrder = jdbcClient
                .sql("SELECT step_type FROM route_step WHERE route_plan_id = :id ORDER BY sequence_no ASC")
                .param("id", routeId)
                .query(String.class)
                .list();
        assertThat(stepTypesInOrder).containsExactly("SEGMENT", "STOP", "SEGMENT", "STOP", "SEGMENT");

        List<Integer> segmentSrids =
                jdbcClient.sql("""
                        SELECT ST_SRID(rs.path::geometry)
                        FROM route_segment rs
                        JOIN route_step st ON st.id = rs.step_id
                        WHERE st.route_plan_id = :id
                        ORDER BY st.sequence_no ASC
                        """).param("id", routeId).query(Integer.class).list();
        assertThat(segmentSrids).containsExactly(4326, 4326, 4326);

        List<BigDecimal> segmentPostgisLengths =
                jdbcClient.sql("""
                        SELECT ROUND(ST_Length(rs.path)::numeric, 2)
                        FROM route_segment rs
                        JOIN route_step st ON st.id = rs.step_id
                        WHERE st.route_plan_id = :id
                        ORDER BY st.sequence_no ASC
                        """).param("id", routeId).query(BigDecimal.class).list();
        assertThat(segmentPostgisLengths)
                .allSatisfy(length -> assertThat(length).isGreaterThan(BigDecimal.valueOf(100_000)));

        List<String> stopNamesInOrder =
                jdbcClient.sql("""
                        SELECT s.name
                        FROM route_stop s
                        JOIN route_step st ON st.id = s.step_id
                        WHERE st.route_plan_id = :id AND ST_SRID(s.location::geometry) = 4326
                        ORDER BY st.sequence_no ASC
                        """).param("id", routeId).query(String.class).list();
        assertThat(stopNamesInOrder).containsExactly("Torun hub", "Lodz warehouse");

        // when: fetch by id & list
        var getResult = mvc.get()
                .uri("/api/v1/routes/{routeId}", routeId)
                .with(keycloakJwt("dispatcher-subject-1", "dispatcher"));
        assertThat(getResult).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "name": "Gdansk-Warsaw delivery",
                  "points": [
                    { "sequence": 1, "pointType": "START", "name": "Gdansk depot" },
                    { "sequence": 2, "pointType": "STOP", "name": "Torun hub" },
                    { "sequence": 3, "pointType": "STOP", "name": "Lodz warehouse" },
                    { "sequence": 4, "pointType": "END", "name": "Warsaw warehouse" }
                  ]
                }
                """);

        var listResult =
                mvc.get().uri("/api/v1/routes?page=0&size=10").with(keycloakJwt("dispatcher-subject-1", "dispatcher"));
        assertThat(listResult).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "page": 0,
                  "size": 10,
                  "totalItems": 1
                }
                """);

        // when: update replaces the complete ordered step list
        String updatePayload = """
                {
                  "name": "Direct Gdansk-Warsaw",
                  "points": [
                    {
                      "pointType": "START",
                      "name": "Gdansk port",
                      "location": { "latitude": 54.405, "longitude": 18.67 }
                    },
                    {
                      "pointType": "END",
                      "name": "Warsaw terminal",
                      "location": { "latitude": 52.2297, "longitude": 21.0122 }
                    }
                  ]
                }
                """;
        var updateResult = mvc.put()
                .uri("/api/v1/routes/{routeId}", routeId)
                .with(keycloakJwt("dispatcher-subject-1", "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(updatePayload);

        // then: updated plan has 1 segment and 0 stops
        assertThat(updateResult).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "name": "Direct Gdansk-Warsaw",
                  "plannedStartAt": null,
                  "plannedEndAt": null,
                  "startPointName": "Gdansk port",
                  "endPointName": "Warsaw terminal",
                  "driver": null,
                  "points": [
                    { "sequence": 1, "pointType": "START", "name": "Gdansk port" },
                    { "sequence": 2, "pointType": "END", "name": "Warsaw terminal", "plannedArrivalAt": null }
                  ]
                }
                """);

        List<String> updatedStepTypes = jdbcClient
                .sql("SELECT step_type FROM route_step WHERE route_plan_id = :id ORDER BY sequence_no ASC")
                .param("id", routeId)
                .query(String.class)
                .list();
        assertThat(updatedStepTypes).containsExactly("SEGMENT");

        // when: delete
        var deleteResult = mvc.delete()
                .uri("/api/v1/routes/{routeId}", routeId)
                .with(keycloakJwt("dispatcher-subject-1", "dispatcher"));
        assertThat(deleteResult).hasStatus(HttpStatus.NO_CONTENT);

        // then: subsequent fetch returns 404
        var afterDelete = mvc.get()
                .uri("/api/v1/routes/{routeId}", routeId)
                .with(keycloakJwt("dispatcher-subject-1", "dispatcher"));
        assertThat(afterDelete).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldRejectUpdateAndDeleteWithConflict_whenRoutePlanIsAssigned() {
        // given
        String createPayload = """
                {
                  "name": "Assigned route",
                  "points": [
                    { "pointType": "START", "name": "A", "location": { "latitude": 54.352, "longitude": 18.6466 } },
                    { "pointType": "END", "name": "B", "location": { "latitude": 52.2297, "longitude": 21.0122 } }
                  ]
                }
                """;
        var created = mvc.post()
                .uri("/api/v1/routes")
                .with(keycloakJwt("dispatcher-1", "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(createPayload)
                .exchange();
        assertThat(created).hasStatus(HttpStatus.CREATED);
        UUID routeId =
                UUID.fromString(created.getResponse().getHeader("Location").substring("/api/v1/routes/".length()));

        jdbcClient
                .sql("UPDATE route_plan SET status = 'ASSIGNED' WHERE id = :id")
                .param("id", routeId)
                .update();

        // when
        var updateResult = mvc.put()
                .uri("/api/v1/routes/{routeId}", routeId)
                .with(keycloakJwt("dispatcher-1", "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(createPayload);
        var deleteResult =
                mvc.delete().uri("/api/v1/routes/{routeId}", routeId).with(keycloakJwt("dispatcher-1", "dispatcher"));

        // then
        assertThat(updateResult)
                .hasStatus(HttpStatus.CONFLICT)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(deleteResult)
                .hasStatus(HttpStatus.CONFLICT)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    void shouldRejectInvalidRouteEndToEndWithProblemDetail_whenStageOrderingIsBroken() {
        // given
        String brokenPayload = """
                {
                  "name": "Broken order",
                  "points": [
                    { "pointType": "END", "name": "B", "location": { "latitude": 52.2297, "longitude": 21.0122 } },
                    { "pointType": "START", "name": "A", "location": { "latitude": 54.352, "longitude": 18.6466 } }
                  ]
                }
                """;

        // when
        var result = mvc.post()
                .uri("/api/v1/routes")
                .with(keycloakJwt("dispatcher-1", "dispatcher"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(brokenPayload);

        // then
        assertThat(result)
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .bodyJson()
                .isLenientlyEqualTo("""
                        {
                          "status": 422,
                          "code": "INVALID_ROUTE_PLAN"
                        }
                        """);
    }

    private static String responseBody(MvcTestResult result) {
        try {
            return result.getResponse().getContentAsString();
        } catch (UnsupportedEncodingException e) {
            throw new UncheckedIOException(e);
        }
    }
}
