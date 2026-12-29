package pl.projektgrupowy.logistics.tracking.internal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;

record LocationIngestionRequest(
        @NotNull Instant recordedAt,
        @NotNull @Valid GeoPointRequest position,
        @NotNull @DecimalMin("0.0") @DecimalMax("999999.99") BigDecimal speedKmh,
        @NotNull SharingState sharingState) {}
