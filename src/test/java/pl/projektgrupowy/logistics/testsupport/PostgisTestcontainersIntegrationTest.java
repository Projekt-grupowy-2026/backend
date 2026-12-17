package pl.projektgrupowy.logistics.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.TimeZone;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

@RepositoryIntegrationTest
class PostgisTestcontainersIntegrationTest {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @Test
    void shouldExposePostgisAndUtcTimezone_whenRunningRepositoryIntegrationTest() {
        // given
        var jdbcClient = JdbcClient.create(dataSource);

        // when
        var postgisVersion =
                jdbcClient.sql("SELECT PostGIS_Version()").query(String.class).single();

        // then
        assertThat(postgisVersion).startsWith("3.");
        assertThat(TimeZone.getDefault().getID()).isEqualTo("UTC");
    }

    @Test
    void shouldTruncateApplicationTablesAndPreservePostgisMetadata_whenCleaningDatabase() {
        // given
        var jdbcClient = JdbcClient.create(dataSource);
        jdbcClient
                .sql("CREATE TABLE IF NOT EXISTS cleaner_probe (id INT PRIMARY KEY)")
                .update();
        try {
            jdbcClient.sql("INSERT INTO cleaner_probe (id) VALUES (1)").update();

            // when
            databaseCleaner.clean();

            // then
            var probeCount = jdbcClient
                    .sql("SELECT COUNT(*) FROM cleaner_probe")
                    .query(Integer.class)
                    .single();
            var spatialRefSysCount = jdbcClient
                    .sql("SELECT COUNT(*) FROM spatial_ref_sys")
                    .query(Integer.class)
                    .single();
            assertThat(probeCount).isZero();
            assertThat(spatialRefSysCount).isPositive();
        } finally {
            jdbcClient.sql("DROP TABLE IF EXISTS cleaner_probe").update();
        }
    }
}
