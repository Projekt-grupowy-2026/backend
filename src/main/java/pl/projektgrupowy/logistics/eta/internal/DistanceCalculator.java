package pl.projektgrupowy.logistics.eta.internal;

interface DistanceCalculator {

    double remainingSegmentDistanceMeters(
            double vehicleLat,
            double vehicleLon,
            double segStartLat,
            double segStartLon,
            double segEndLat,
            double segEndLon);

    double distanceMeters(double lat1, double lon1, double lat2, double lon2);
}
