package pl.projektgrupowy.logistics.planning.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class RoutePlanValidatorTest {

    private static final double DEFAULT_SPEED_KMH = 50.0;
    private static final GeoPointDto GDANSK = new GeoPointDto(54.352, 18.6466);
    private static final GeoPointDto LODZ = new GeoPointDto(51.7592, 19.455);
    private static final GeoPointDto WARSAW = new GeoPointDto(52.2297, 21.0122);

    @Test
    void shouldBuildOrderedSegmentsAndStopsWithSchedule_whenRouteHasStopsAndPlannedStart() {
        // given
        Instant plannedStart = Instant.parse("2026-12-10T08:30:00Z");
        var request = new RoutePlanRequest(
                "  Gdansk-Warsaw delivery  ",
                List.of(
                        new RoutePointInput(RoutePointType.START, "Gdansk depot", GDANSK, null, null),
                        new RoutePointInput(RoutePointType.STOP, "Lodz warehouse", LODZ, StopType.UNLOADING, 1800),
                        new RoutePointInput(RoutePointType.END, "Warsaw warehouse", WARSAW, null, null)),
                plannedStart);

        // when
        var validated = RoutePlanValidator.validateAndBuild(request, DEFAULT_SPEED_KMH);

        // then
        assertThat(validated.name()).isEqualTo("Gdansk-Warsaw delivery");
        assertThat(validated.startPoint().getSRID()).isEqualTo(4326);
        assertThat(validated.startPoint().getX()).isEqualTo(GDANSK.longitude());
        assertThat(validated.startPoint().getY()).isEqualTo(GDANSK.latitude());
        assertThat(validated.endPoint().getSRID()).isEqualTo(4326);
        assertThat(validated.endPoint().getX()).isEqualTo(WARSAW.longitude());
        assertThat(validated.endPoint().getY()).isEqualTo(WARSAW.latitude());

        assertThat(validated.segments()).hasSize(2);
        assertThat(validated.stops()).hasSize(1);

        var firstSegment = validated.segments().get(0);
        var stop = validated.stops().get(0);
        var secondSegment = validated.segments().get(1);

        assertThat(firstSegment.sequenceNo()).isEqualTo(1);
        assertThat(stop.sequenceNo()).isEqualTo(2);
        assertThat(secondSegment.sequenceNo()).isEqualTo(3);

        assertThat(firstSegment.path().getSRID()).isEqualTo(4326);
        assertThat(firstSegment.path().getNumPoints()).isEqualTo(2);
        assertThat(firstSegment.plannedDistanceM()).isPositive();
        assertThat(firstSegment.plannedDurationSeconds())
                .isEqualTo(RouteGeometry.estimateDurationSeconds(firstSegment.plannedDistanceM(), DEFAULT_SPEED_KMH));
        assertThat(RouteGeometry.estimateDurationSeconds(java.math.BigDecimal.valueOf(50_000), DEFAULT_SPEED_KMH))
                .isEqualTo(3600);

        assertThat(stop.plannedStartAt()).isEqualTo(firstSegment.plannedArrivalAt());
        assertThat(secondSegment.plannedArrivalAt())
                .isEqualTo(stop.plannedStartAt().plusSeconds(1800).plusSeconds(secondSegment.plannedDurationSeconds()));
        assertThat(validated.plannedEndAt()).isEqualTo(secondSegment.plannedArrivalAt());
    }

    @Test
    void shouldBuildSingleSegmentWithNullSchedule_whenRouteHasNoStopsAndNoPlannedStart() {
        // given
        var request = new RoutePlanRequest(
                "Direct route",
                List.of(
                        new RoutePointInput(RoutePointType.START, "Gdansk depot", GDANSK, null, null),
                        new RoutePointInput(RoutePointType.END, "Warsaw warehouse", WARSAW, null, null)),
                null);

        // when
        var validated = RoutePlanValidator.validateAndBuild(request, DEFAULT_SPEED_KMH);

        // then
        assertThat(validated.segments()).hasSize(1);
        assertThat(validated.stops()).isEmpty();
        assertThat(validated.plannedStartAt()).isNull();
        assertThat(validated.plannedEndAt()).isNull();
        assertThat(validated.segments().getFirst().plannedArrivalAt()).isNull();
    }

    @Test
    void shouldHalveSegmentDuration_whenConfiguredSpeedIsHundredKmhInsteadOfFifty() {
        // given
        Instant plannedStart = Instant.parse("2026-12-10T08:30:00Z");
        var request = new RoutePlanRequest(
                "Direct route",
                List.of(
                        new RoutePointInput(RoutePointType.START, "Gdansk depot", GDANSK, null, null),
                        new RoutePointInput(RoutePointType.END, "Warsaw warehouse", WARSAW, null, null)),
                plannedStart);

        // when
        var validatedAt50 = RoutePlanValidator.validateAndBuild(request, 50.0);
        var validatedAt100 = RoutePlanValidator.validateAndBuild(request, 100.0);

        // then
        int durationAt50 = validatedAt50.segments().getFirst().plannedDurationSeconds();
        int durationAt100 = validatedAt100.segments().getFirst().plannedDurationSeconds();
        assertThat(durationAt100)
                .isEqualTo(RouteGeometry.estimateDurationSeconds(
                        validatedAt100.segments().getFirst().plannedDistanceM(), 100.0));
        assertThat(durationAt100).isCloseTo(durationAt50 / 2, within(1));
        assertThat(validatedAt100.plannedEndAt()).isEqualTo(plannedStart.plusSeconds(durationAt100));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidRoutePlans")
    void shouldRejectInvalidRoutePlan_whenValidationRulesAreViolated(
            String description, RoutePlanRequest request, String expectedField) {
        // when & then
        assertThatThrownBy(() -> RoutePlanValidator.validateAndBuild(request, DEFAULT_SPEED_KMH))
                .isInstanceOf(InvalidRoutePlanException.class)
                .satisfies(ex -> assertThat(((InvalidRoutePlanException) ex).getErrors())
                        .extracting(InvalidRoutePlanException.FieldValidationError::field)
                        .contains(expectedField));
    }

    private static Stream<Arguments> invalidRoutePlans() {
        var validStart = new RoutePointInput(RoutePointType.START, "Start", GDANSK, null, null);
        var validStop = new RoutePointInput(RoutePointType.STOP, "Stop", LODZ, StopType.UNLOADING, 600);
        var validEnd = new RoutePointInput(RoutePointType.END, "End", WARSAW, null, null);

        return Stream.of(
                Arguments.of(
                        "blank route name", new RoutePlanRequest("   ", List.of(validStart, validEnd), null), "name"),
                Arguments.of("empty points list", new RoutePlanRequest("Empty", List.of(), null), "points"),
                Arguments.of("single point route", new RoutePlanRequest("Single", List.of(validStart), null), "points"),
                Arguments.of(
                        "first point is not START",
                        new RoutePlanRequest("No start", List.of(validStop, validEnd), null),
                        "points[0].pointType"),
                Arguments.of(
                        "last point is not END",
                        new RoutePlanRequest("No end", List.of(validStart, validStop), null),
                        "points[1].pointType"),
                Arguments.of(
                        "intermediate point is START",
                        new RoutePlanRequest("Duplicate start", List.of(validStart, validStart, validEnd), null),
                        "points[1].pointType"),
                Arguments.of(
                        "intermediate point is END",
                        new RoutePlanRequest("Early end", List.of(validStart, validEnd, validEnd), null),
                        "points[1].pointType"),
                Arguments.of(
                        "latitude above 90",
                        new RoutePlanRequest(
                                "Bad lat",
                                List.of(
                                        new RoutePointInput(
                                                RoutePointType.START, "Start", new GeoPointDto(91.0, 18.0), null, null),
                                        validEnd),
                                null),
                        "points[0].location.latitude"),
                Arguments.of(
                        "longitude below -180",
                        new RoutePlanRequest(
                                "Bad lon",
                                List.of(
                                        validStart,
                                        new RoutePointInput(
                                                RoutePointType.END, "End", new GeoPointDto(52.0, -181.0), null, null)),
                                null),
                        "points[1].location.longitude"),
                Arguments.of(
                        "STOP missing stopType",
                        new RoutePlanRequest(
                                "Missing stopType",
                                List.of(
                                        validStart,
                                        new RoutePointInput(RoutePointType.STOP, "Stop", LODZ, null, 600),
                                        validEnd),
                                null),
                        "points[1].stopType"),
                Arguments.of(
                        "STOP with negative duration",
                        new RoutePlanRequest(
                                "Negative duration",
                                List.of(
                                        validStart,
                                        new RoutePointInput(
                                                RoutePointType.STOP, "Stop", LODZ, StopType.DRIVER_BREAK, -1),
                                        validEnd),
                                null),
                        "points[1].plannedDurationSeconds"),
                Arguments.of(
                        "START with stopType",
                        new RoutePlanRequest(
                                "Start stopType",
                                List.of(
                                        new RoutePointInput(
                                                RoutePointType.START, "Start", GDANSK, StopType.OTHER, null),
                                        validEnd),
                                null),
                        "points[0].stopType"),
                Arguments.of(
                        "END with plannedDurationSeconds",
                        new RoutePlanRequest(
                                "End duration",
                                List.of(validStart, new RoutePointInput(RoutePointType.END, "End", WARSAW, null, 300)),
                                null),
                        "points[1].plannedDurationSeconds"),
                Arguments.of(
                        "consecutive points with identical coordinates",
                        new RoutePlanRequest(
                                "Zero distance",
                                List.of(
                                        validStart,
                                        new RoutePointInput(RoutePointType.END, "Same spot", GDANSK, null, null)),
                                null),
                        "points[1].location"));
    }
}
