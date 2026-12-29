package pl.projektgrupowy.logistics.eta.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import pl.projektgrupowy.logistics.testsupport.RepositoryIntegrationTest;

@RepositoryIntegrationTest
class PostgisDistanceCalculatorIntegrationTest {

    @Autowired
    private DataSource dataSource;

    private PostgisDistanceCalculator calculator;

    @BeforeEach
    void setUp() {
        calculator = new PostgisDistanceCalculator(JdbcClient.create(dataSource));
    }

    @Test
    void shouldComputeGeodesicPointDistanceWithLongitudeLatitudeOrder() {
        // given: one degree of longitude at ~54.35N is ~65 km (whereas 1 degree of latitude is ~111 km)
        double lat = 54.352;
        double lon1 = 18.6466;
        double lon2 = 19.6466;

        // when
        double distanceMeters = calculator.distanceMeters(lat, lon1, lat, lon2);

        // then
        assertThat(distanceMeters).isCloseTo(65000.0, within(1500.0));
    }

    @Test
    void shouldProjectOffSegmentVehicleOntoLine_whenComputingRemainingSegmentDistance() {
        // given: segment from (52.0, 19.0) to (52.0, 20.0); vehicle offset north above the midpoint
        double totalMeters = calculator.distanceMeters(52.0, 19.0, 52.0, 20.0);

        // when
        double remainingMeters = calculator.remainingSegmentDistanceMeters(52.1, 19.5, 52.0, 19.0, 52.0, 20.0);

        // then
        assertThat(remainingMeters).isCloseTo(totalMeters / 2.0, within(50.0));
    }

    @Test
    void shouldProjectDiagonallyOnSpheroid_whenVehicleIsOffsetAtPolishLatitudes() {
        // given: Gdansk-Warsaw segment; offset (+0.06 lat, +0.15 lon) is perpendicular on the spheroid at ~53.3N
        // (planar EPSG:4326 projection shifts the closest point ~10 km closer to Warsaw)
        double totalMeters = calculator.distanceMeters(54.352, 18.6466, 52.2297, 21.0122);

        // when
        double remainingMeters =
                calculator.remainingSegmentDistanceMeters(53.35085, 19.9794, 54.352, 18.6466, 52.2297, 21.0122);

        // then
        assertThat(remainingMeters).isCloseTo(totalMeters / 2.0, within(2000.0));
    }

    @Test
    void shouldReturnZero_whenSegmentIsDegenerateZeroLength() {
        // when
        double remainingMeters = calculator.remainingSegmentDistanceMeters(52.1, 19.5, 52.0, 19.0, 52.0, 19.0);

        // then
        assertThat(remainingMeters).isZero();
    }
}
