package pl.projektgrupowy.logistics.eta.internal;

import java.sql.Types;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.projektgrupowy.logistics.planning.RoutePlanDirectory;
import pl.projektgrupowy.logistics.planning.RouteStepSummary;
import pl.projektgrupowy.logistics.tracking.TripId;
import pl.projektgrupowy.logistics.tracking.TripTrackingDirectory;
import pl.projektgrupowy.logistics.tracking.TripTrackingSnapshot;

@Service
class EtaRecalculationService {

    private static final String LOCK_TRIP_SQL =
            "SELECT pg_advisory_xact_lock(hashtextextended(CAST(:tripId AS text), 0))";

    private static final String UPSERT_ETA_SQL = """
            INSERT INTO trip_step_eta (
                trip_execution_id, route_step_id, estimated_arrival_at,
                delay_minutes, delay_status, calculated_at)
            VALUES (
                :tripExecutionId, :routeStepId, :estimatedArrivalAt,
                :delayMinutes, :delayStatus, :calculatedAt)
            ON CONFLICT (trip_execution_id, route_step_id) DO UPDATE SET
                estimated_arrival_at = EXCLUDED.estimated_arrival_at,
                delay_minutes        = EXCLUDED.delay_minutes,
                delay_status         = EXCLUDED.delay_status,
                calculated_at        = EXCLUDED.calculated_at
            """;

    private final TripTrackingDirectory tripTrackingDirectory;
    private final RoutePlanDirectory routePlanDirectory;
    private final EtaCalculator etaCalculator;
    private final JdbcClient jdbcClient;
    private final Clock clock;

    EtaRecalculationService(
            TripTrackingDirectory tripTrackingDirectory,
            RoutePlanDirectory routePlanDirectory,
            EtaCalculator etaCalculator,
            JdbcClient jdbcClient,
            Clock clock) {
        this.tripTrackingDirectory = tripTrackingDirectory;
        this.routePlanDirectory = routePlanDirectory;
        this.etaCalculator = etaCalculator;
        this.jdbcClient = jdbcClient;
        this.clock = clock;
    }

    @Transactional
    void recalculate(TripId tripId) {
        // Serialize concurrent recalculations per trip to prevent stale overwrites and duplicate inserts.
        jdbcClient
                .sql(LOCK_TRIP_SQL)
                .param("tripId", tripId.value().toString())
                .query((rs, rowNum) -> 1)
                .list();

        Optional<TripTrackingSnapshot> snapshotOpt = tripTrackingDirectory.findSnapshotByTripId(tripId);
        if (snapshotOpt.isEmpty()) {
            return;
        }
        TripTrackingSnapshot snapshot = snapshotOpt.get();
        List<RouteStepSummary> orderedSteps = routePlanDirectory.findStepsByRouteId(snapshot.routeId());
        if (orderedSteps.isEmpty()) {
            return;
        }

        Instant now = clock.instant();
        List<CalculatedStepEta> calculated = etaCalculator.calculate(snapshot, orderedSteps, now);

        for (CalculatedStepEta item : calculated) {
            OffsetDateTime estimatedArrivalAt = item.estimatedArrivalAt() != null
                    ? OffsetDateTime.ofInstant(item.estimatedArrivalAt(), ZoneOffset.UTC)
                    : null;
            OffsetDateTime calculatedAt = OffsetDateTime.ofInstant(item.calculatedAt(), ZoneOffset.UTC);

            jdbcClient
                    .sql(UPSERT_ETA_SQL)
                    .param("tripExecutionId", item.tripId())
                    .param("routeStepId", item.routeStepId())
                    .param("estimatedArrivalAt", estimatedArrivalAt, Types.TIMESTAMP_WITH_TIMEZONE)
                    .param("delayMinutes", item.delayMinutes(), Types.INTEGER)
                    .param("delayStatus", item.delayStatus().name(), Types.VARCHAR)
                    .param("calculatedAt", calculatedAt, Types.TIMESTAMP_WITH_TIMEZONE)
                    .update();
        }
    }
}
