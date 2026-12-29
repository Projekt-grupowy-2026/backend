package pl.projektgrupowy.logistics.tracking.internal;

import java.math.BigDecimal;
import java.time.Instant;

record LocationSampleResponse(
        Instant recordedAt,
        Instant receivedAt,
        TripGeoPointResponse position,
        BigDecimal speedKmh,
        SharingState sharingState) {}
