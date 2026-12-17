package pl.projektgrupowy.logistics.planning.internal;

import java.time.Instant;
import java.util.UUID;

record RouteAssignmentResponse(UUID id, UUID routeId, UUID driverParticipantId, UUID tripId, Instant assignedAt) {}
