package pl.projektgrupowy.logistics.planning.internal;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;

record RoutePointResponse(
        UUID id,
        int sequence,
        RoutePointType pointType,
        String name,
        GeoPointDto location,
        @JsonInclude(JsonInclude.Include.NON_NULL) StopType stopType,
        @JsonInclude(JsonInclude.Include.NON_NULL) Integer plannedDurationSeconds,
        Instant plannedArrivalAt) {}
