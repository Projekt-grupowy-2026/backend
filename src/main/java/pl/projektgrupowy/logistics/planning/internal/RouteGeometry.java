package pl.projektgrupowy.logistics.planning.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;

final class RouteGeometry {

    static final int WGS84_SRID = 4326;
    private static final double EARTH_MEAN_RADIUS_METERS = 6_371_008.8;
    private static final GeometryFactory GEOMETRY_FACTORY = new GeometryFactory(new PrecisionModel(), WGS84_SRID);

    private RouteGeometry() {}

    static boolean isValidLatitude(Double latitude) {
        return latitude != null && Double.isFinite(latitude) && latitude >= -90.0 && latitude <= 90.0;
    }

    static boolean isValidLongitude(Double longitude) {
        return longitude != null && Double.isFinite(longitude) && longitude >= -180.0 && longitude <= 180.0;
    }

    static Point createPoint(double latitude, double longitude) {
        if (!isValidLatitude(latitude) || !isValidLongitude(longitude)) {
            throw new IllegalArgumentException(
                    "Coordinates out of WGS 84 bounds: lat=" + latitude + ", lon=" + longitude);
        }
        return GEOMETRY_FACTORY.createPoint(new Coordinate(longitude, latitude));
    }

    static LineString createLineString(List<GeoPointDto> coordinates) {
        if (coordinates == null || coordinates.size() < 2) {
            throw new IllegalArgumentException("LineString requires at least 2 points");
        }
        Coordinate[] jtsCoords = new Coordinate[coordinates.size()];
        for (int i = 0; i < coordinates.size(); i++) {
            GeoPointDto pt = coordinates.get(i);
            if (pt == null || !isValidLatitude(pt.latitude()) || !isValidLongitude(pt.longitude())) {
                throw new IllegalArgumentException("Invalid coordinate at index " + i);
            }
            jtsCoords[i] = new Coordinate(pt.longitude(), pt.latitude());
        }
        return GEOMETRY_FACTORY.createLineString(jtsCoords);
    }

    static BigDecimal haversineDistanceMeters(GeoPointDto from, GeoPointDto to) {
        double lat1 = Math.toRadians(from.latitude());
        double lat2 = Math.toRadians(to.latitude());
        double deltaLat = lat2 - lat1;
        double deltaLon = Math.toRadians(to.longitude() - from.longitude());

        double sinHalfLat = Math.sin(deltaLat / 2.0);
        double sinHalfLon = Math.sin(deltaLon / 2.0);
        double a = sinHalfLat * sinHalfLat + Math.cos(lat1) * Math.cos(lat2) * sinHalfLon * sinHalfLon;
        double c = 2.0 * Math.atan2(Math.sqrt(a), Math.sqrt(Math.max(0.0, 1.0 - a)));
        double meters = EARTH_MEAN_RADIUS_METERS * c;
        return BigDecimal.valueOf(meters).setScale(2, RoundingMode.HALF_UP);
    }

    static int estimateDurationSeconds(BigDecimal distanceMeters, double defaultAverageSpeedKmh) {
        if (distanceMeters == null || distanceMeters.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Distance must be positive");
        }
        if (!Double.isFinite(defaultAverageSpeedKmh) || defaultAverageSpeedKmh <= 0.0) {
            throw new IllegalArgumentException("defaultAverageSpeedKmh must be finite and > 0");
        }
        double speedMps = defaultAverageSpeedKmh * 1_000.0 / 3_600.0;
        long seconds = Math.round(distanceMeters.doubleValue() / speedMps);
        return (int) Math.max(1L, seconds);
    }

    static GeoPointDto toDto(Point point) {
        return new GeoPointDto(point.getY(), point.getX());
    }
}
