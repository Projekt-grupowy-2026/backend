package pl.projektgrupowy.logistics.tracking.internal;

import java.time.Instant;
import java.util.UUID;

record TripRouteSummaryResponse(
        UUID id, String name, String startPointName, String endPointName, Instant plannedStartAt) {}
