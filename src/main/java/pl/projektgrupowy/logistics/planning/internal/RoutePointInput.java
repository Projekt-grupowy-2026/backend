package pl.projektgrupowy.logistics.planning.internal;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

record RoutePointInput(
        @NotNull RoutePointType pointType,
        @NotBlank @Size(max = 200) String name,
        @NotNull @Valid GeoPointDto location,
        StopType stopType,
        @Min(0) Integer plannedDurationSeconds) {}
