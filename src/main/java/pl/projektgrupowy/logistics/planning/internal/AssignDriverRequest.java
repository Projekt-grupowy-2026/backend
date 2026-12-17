package pl.projektgrupowy.logistics.planning.internal;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

record AssignDriverRequest(@NotNull UUID driverParticipantId) {}
