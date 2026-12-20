package pl.projektgrupowy.logistics.tracking.internal;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;

record TripRoutePointResponse(
        UUID id,
        int sequence,
        String pointType,
        String name,
        TripGeoPointResponse location,
        @JsonInclude(JsonInclude.Include.NON_NULL) String stopType,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer plannedDurationSeconds,
        Instant plannedArrivalAt) {}
