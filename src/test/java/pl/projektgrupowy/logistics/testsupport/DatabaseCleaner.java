package pl.projektgrupowy.logistics.testsupport;

import java.util.Set;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;

public class DatabaseCleaner {

    private static final Set<String> EXCLUDED_TABLES =
            Set.of("flyway_schema_history", "spatial_ref_sys", "event_publication", "event_publication_archive");

    private final JdbcClient jdbcClient;

    public DatabaseCleaner(DataSource dataSource) {
        this.jdbcClient = JdbcClient.create(dataSource);
    }

    public void clean() {
        var tables =
                jdbcClient
                        .sql("SELECT tablename FROM pg_tables WHERE schemaname = 'public'")
                        .query(String.class)
                        .list()
                        .stream()
                        .filter(table -> !EXCLUDED_TABLES.contains(table))
                        .sorted()
                        .toList();

        if (tables.isEmpty()) {
            return;
        }

        var tableList = tables.stream()
                .map(table -> "\"public\".\"" + table.replace("\"", "\"\"") + "\"")
                .collect(Collectors.joining(", "));
        jdbcClient
                .sql("TRUNCATE TABLE " + tableList + " RESTART IDENTITY CASCADE")
                .update();
    }
}
