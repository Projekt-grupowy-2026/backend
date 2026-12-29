package pl.projektgrupowy.logistics.eta.internal;

import java.util.Objects;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class PostgisDistanceCalculator implements DistanceCalculator {

    private static final String REMAINING_SEGMENT_DISTANCE_SQL = """
            SELECT ST_Distance(
                ST_ClosestPoint(
                    ST_MakeLine(
                        ST_SetSRID(ST_MakePoint(:sLon, :sLat), 4326),
                        ST_SetSRID(ST_MakePoint(:eLon, :eLat), 4326)
                    )::geography,
                    ST_SetSRID(ST_MakePoint(:vLon, :vLat), 4326)::geography
                ),
                ST_SetSRID(ST_MakePoint(:eLon, :eLat), 4326)::geography
            )
            """;

    private static final String POINT_DISTANCE_SQL = """
            SELECT ST_Distance(
                ST_SetSRID(ST_MakePoint(:lon1, :lat1), 4326)::geography,
                ST_SetSRID(ST_MakePoint(:lon2, :lat2), 4326)::geography
            )
            """;

    private final JdbcClient jdbcClient;

    PostgisDistanceCalculator(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public double remainingSegmentDistanceMeters(
            double vehicleLat,
            double vehicleLon,
            double segStartLat,
            double segStartLon,
            double segEndLat,
            double segEndLon) {
        if (segStartLat == segEndLat && segStartLon == segEndLon) {
            return 0.0;
        }
        Double distance = jdbcClient
                .sql(REMAINING_SEGMENT_DISTANCE_SQL)
                .param("sLon", segStartLon)
                .param("sLat", segStartLat)
                .param("eLon", segEndLon)
                .param("eLat", segEndLat)
                .param("vLon", vehicleLon)
                .param("vLat", vehicleLat)
                .query(Double.class)
                .single();
        return Objects.requireNonNull(distance, "PostGIS remaining distance query returned null");
    }

    @Override
    public double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        Double distance = jdbcClient
                .sql(POINT_DISTANCE_SQL)
                .param("lon1", lon1)
                .param("lat1", lat1)
                .param("lon2", lon2)
                .param("lat2", lat2)
                .query(Double.class)
                .single();
        return Objects.requireNonNull(distance, "PostGIS point distance query returned null");
    }
}
