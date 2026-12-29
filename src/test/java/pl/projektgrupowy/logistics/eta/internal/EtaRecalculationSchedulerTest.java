package pl.projektgrupowy.logistics.eta.internal;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pl.projektgrupowy.logistics.tracking.TripId;
import pl.projektgrupowy.logistics.tracking.TripTrackingDirectory;

@ExtendWith(MockitoExtension.class)
class EtaRecalculationSchedulerTest {

    @Mock
    private TripTrackingDirectory tripTrackingDirectory;

    @Mock
    private EtaRecalculationService etaRecalculationService;

    private EtaRecalculationScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new EtaRecalculationScheduler(tripTrackingDirectory, etaRecalculationService);
    }

    @Test
    void shouldRecalculateAllActiveTripsAndContinueAfterFailure_whenOneTripThrows() {
        // given
        TripId trip1 = new TripId(UUID.fromString("11111111-1111-4111-8111-111111111111"));
        TripId trip2 = new TripId(UUID.fromString("22222222-2222-4222-8222-222222222222"));
        TripId trip3 = new TripId(UUID.fromString("33333333-3333-4333-8333-333333333333"));

        when(tripTrackingDirectory.findActiveTripIds()).thenReturn(List.of(trip1, trip2, trip3));
        doThrow(new IllegalStateException("transient failure"))
                .when(etaRecalculationService)
                .recalculate(trip2);

        // when
        scheduler.recalculateActiveTrips();

        // then
        verify(etaRecalculationService).recalculate(trip1);
        verify(etaRecalculationService).recalculate(trip2);
        verify(etaRecalculationService).recalculate(trip3);
    }
}
