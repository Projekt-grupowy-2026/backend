package pl.projektgrupowy.logistics.planning.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static pl.projektgrupowy.logistics.testsupport.TestJwts.keycloakJwt;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import pl.projektgrupowy.logistics.testsupport.PostgisTestcontainersConfig;

@Tag("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgisTestcontainersConfig.class)
@ActiveProfiles("demo")
@AutoConfigureMockMvc
class DemoDataSeederIntegrationTest {

    @Autowired
    private DemoDataSeeder demoDataSeeder;

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void shouldSeedBothDemoScenariosOnStartupAndRemainIdempotent_whenDemoProfileIsActive() {
        // given: ApplicationRunner has already executed on startup under demo profile

        // then: demo participants, routes, stops, assignments, trip executions, and trip steps exist
        assertThat(count("SELECT COUNT(*) FROM participant")).isEqualTo(3L);
        assertThat(count("SELECT COUNT(*) FROM route_plan WHERE status = 'ASSIGNED'"))
                .isEqualTo(2L);
        assertThat(count("SELECT COUNT(*) FROM route_stop")).isEqualTo(4L);
        assertThat(count("SELECT COUNT(*) FROM route_assignment WHERE revoked_at IS NULL"))
                .isEqualTo(2L);
        assertThat(count("SELECT COUNT(*) FROM trip_execution WHERE status = 'PLANNED'"))
                .isEqualTo(2L);
        assertThat(count("SELECT COUNT(*) FROM trip_step_execution WHERE status = 'PLANNED'"))
                .isEqualTo(10L);

        List<String> routeNames = jdbcClient
                .sql("SELECT name FROM route_plan ORDER BY name")
                .query(String.class)
                .list();
        assertThat(routeNames).containsExactly(DemoDataSeeder.SCENARIO_A_NAME, DemoDataSeeder.SCENARIO_B_NAME);

        // when: DemoDataSeeder runs a second time
        demoDataSeeder.run(new DefaultApplicationArguments());

        // then: no duplicate rows are created
        assertThat(count("SELECT COUNT(*) FROM participant")).isEqualTo(3L);
        assertThat(count("SELECT COUNT(*) FROM route_plan")).isEqualTo(2L);
        assertThat(count("SELECT COUNT(*) FROM route_stop")).isEqualTo(4L);
        assertThat(count("SELECT COUNT(*) FROM route_assignment")).isEqualTo(2L);
        assertThat(count("SELECT COUNT(*) FROM trip_execution")).isEqualTo(2L);
        assertThat(count("SELECT COUNT(*) FROM trip_step_execution")).isEqualTo(10L);

        // and: routes are visible through the dispatcher API with stops and assigned drivers
        var routesResult = mvc.get().uri("/api/v1/routes").with(keycloakJwt("demo-dispatcher-1", "dispatcher"));
        assertThat(routesResult).hasStatusOk().bodyJson().isLenientlyEqualTo("""
                {
                  "totalItems": 2,
                  "items": [
                    {
                      "name": "Demo Scenario B: Gdansk - Sopot - Gdynia Bus Line",
                      "status": "ASSIGNED",
                      "startPointName": "Gdansk Glowny",
                      "endPointName": "Gdynia Glowna",
                      "driver": { "displayName": "Piotr Zielinski (Demo)" }
                    },
                    {
                      "name": "Demo Scenario A: Port A - Warehouse B - Warehouse C - Port A",
                      "status": "ASSIGNED",
                      "startPointName": "Port Gdansk (A)",
                      "endPointName": "Port Gdansk (A)",
                      "driver": { "displayName": "Jan Nowak (Demo)" }
                    }
                  ]
                }
                """);
    }

    private long count(String sql) {
        return jdbcClient.sql(sql).query(Long.class).single();
    }
}
