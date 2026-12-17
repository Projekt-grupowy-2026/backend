package pl.projektgrupowy.logistics.planning.internal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

record RoutePlanRequest(
        @NotBlank @Size(max = 200) String name,
        @NotNull @Size(min = 2) List<@NotNull @Valid RoutePointInput> points,
        Instant plannedStartAt) {}
