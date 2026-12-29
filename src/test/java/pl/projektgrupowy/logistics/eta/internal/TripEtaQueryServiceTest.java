package pl.projektgrupowy.logistics.eta.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pl.projektgrupowy.logistics.planning.RouteId;
import pl.projektgrupowy.logistics.planning.RoutePlanDirectory;
import pl.projektgrupowy.logistics.planning.RouteStepSummary;
import pl.projektgrupowy.logistics.tracking.TripEtaLookup;
import pl.projektgrupowy.logistics.tracking.TripId;
import pl.projektgrupowy.logistics.tracking.TripStepEtaSummary;
import pl.projektgrupowy.logistics.tracking.TripTrackingDirectory;
import pl.projektgrupowy.logistics.tracking.TripTrackingSnapshot;

@ExtendWith(MockitoExtension.class)
class TripEtaQueryServiceTest {

    private static final UUID TRIP_ID = UUID.fromString("6d5f7c11-22e3-44a5-8899-aabbccddeeff");
    private static final RouteId ROUTE_ID = new RouteId(UUID.fromString("8b6a5a38-25de-4e88-bf52-0a0a9e3f2a11"));
    private static final Instant CALCULATED_AT = Instant.parse("2026-12-10T09:05:13Z");

    @Mock
    private TripTrackingDirectory tripTrackingDirectory;

    @Mock
    private RoutePlanDirectory routePlanDirectory;

    @Mock
    private TripEtaLookup tripEtaLookup;

    private TripEtaQueryService service;

    @BeforeEach
    void setUp() {
        service = new TripEtaQueryService(tripTrackingDirectory, routePlanDirectory, tripEtaLookup);
    }

    @Test
    void shouldOrderEtasByRouteStepSequence_whenStepUuidsAreInReverseOrder() {
        // given: sequence 1 has the largest UUID, sequence 3 has the smallest UUID
        UUID seq1Id = UUID.fromString("ffffffff-ffff-4fff-8fff-ffffffffffff");
        UUID seq2Id = UUID.fromString("88888888-8888-4888-8888-888888888888");
        UUID seq3Id = UUID.fromString("11111111-1111-4111-8111-111111111111");

        TripStepEtaSummary etaSeq1 =
                new TripStepEtaSummary(TRIP_ID, seq1Id, CALCULATED_AT.plusSeconds(300), 0, "ON_TIME", CALCULATED_AT);
        TripStepEtaSummary etaSeq2 =
                new TripStepEtaSummary(TRIP_ID, seq2Id, null, null, "NOT_APPLICABLE", CALCULATED_AT);
        TripStepEtaSummary etaSeq3 =
                new TripStepEtaSummary(TRIP_ID, seq3Id, CALCULATED_AT.plusSeconds(900), 0, "ON_TIME", CALCULATED_AT);

        when(tripTrackingDirectory.findSnapshotByTripId(new TripId(TRIP_ID))).thenReturn(Optional.of(snapshot()));
        when(tripEtaLookup.findByTripId(TRIP_ID)).thenReturn(List.of(etaSeq3, etaSeq2, etaSeq1));
        when(routePlanDirectory.findStepsByRouteId(ROUTE_ID))
                .thenReturn(List.of(step(seq1Id, 1, "SEGMENT"), step(seq2Id, 2, "STOP"), step(seq3Id, 3, "SEGMENT")));

        // when
        List<TripStepEtaSummary> result = service.getTripEta(TRIP_ID);

        // then
        assertThat(result).containsExactly(etaSeq1, etaSeq2, etaSeq3);
    }

    @Test
    void shouldReturnEmptyListWithoutLoadingSteps_whenNoEtaRowsExist() {
        // given
        when(tripTrackingDirectory.findSnapshotByTripId(new TripId(TRIP_ID))).thenReturn(Optional.of(snapshot()));
        when(tripEtaLookup.findByTripId(TRIP_ID)).thenReturn(List.of());

        // when
        List<TripStepEtaSummary> result = service.getTripEta(TRIP_ID);

        // then
        assertThat(result).isEmpty();
        verifyNoInteractions(routePlanDirectory);
    }

    @Test
    void shouldThrowTripNotFound_whenTripDoesNotExist() {
        // given
        when(tripTrackingDirectory.findSnapshotByTripId(new TripId(TRIP_ID))).thenReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> service.getTripEta(TRIP_ID)).isInstanceOf(EtaTripNotFoundException.class);
        verifyNoInteractions(tripEtaLookup, routePlanDirectory);
    }

    private static TripTrackingSnapshot snapshot() {
        return new TripTrackingSnapshot(
                new TripId(TRIP_ID), ROUTE_ID, "IN_PROGRESS", CALCULATED_AT.minusSeconds(60), null, List.of(), null);
    }

    private static RouteStepSummary step(UUID stepId, int sequenceNo, String stepType) {
        return new RouteStepSummary(
                stepId,
                sequenceNo,
                stepType,
                "SEGMENT".equals(stepType) ? new BigDecimal("10000.00") : null,
                600,
                CALCULATED_AT,
                CALCULATED_AT.plusSeconds(600),
                null,
                null,
                54.352,
                18.6466,
                52.2297,
                21.0122);
    }
}
