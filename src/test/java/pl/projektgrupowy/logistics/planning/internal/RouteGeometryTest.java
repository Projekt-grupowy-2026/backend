package pl.projektgrupowy.logistics.planning.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class RouteGeometryTest {

    @Test
    void shouldHalveEstimatedDuration_whenSpeedDoublesFromFiftyToHundredKmh() {
        // given
        BigDecimal distanceMeters = BigDecimal.valueOf(50_000);

        // when
        int durationAt50Kmh = RouteGeometry.estimateDurationSeconds(distanceMeters, 50.0);
        int durationAt100Kmh = RouteGeometry.estimateDurationSeconds(distanceMeters, 100.0);

        // then
        assertThat(durationAt50Kmh).isEqualTo(3600);
        assertThat(durationAt100Kmh).isEqualTo(1800);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidSpeeds")
    void shouldThrowIllegalArgumentException_whenSpeedIsNotFinitePositive(String description, double speed) {
        // when & then
        assertThatThrownBy(() -> RouteGeometry.estimateDurationSeconds(BigDecimal.valueOf(1000), speed))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("defaultAverageSpeedKmh must be finite and > 0");
    }

    private static Stream<Arguments> invalidSpeeds() {
        return Stream.of(
                Arguments.of("zero speed", 0.0),
                Arguments.of("negative speed", -5.0),
                Arguments.of("NaN speed", Double.NaN),
                Arguments.of("positive infinity", Double.POSITIVE_INFINITY),
                Arguments.of("negative infinity", Double.NEGATIVE_INFINITY));
    }
}
