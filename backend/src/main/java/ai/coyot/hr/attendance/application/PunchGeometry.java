package ai.coyot.hr.attendance.application;

/** Distances on the earth between two map points, for the "inside the branch radius" check. */
final class PunchGeometry {

    /** Mean radius of the earth in metres. */
    static final double EARTH_RADIUS_M = 6_371_008.8;

    private PunchGeometry() {
    }

    /** The great-circle distance in metres (haversine). */
    static double metres(double latitude1, double longitude1, double latitude2, double longitude2) {
        var p1 = Math.toRadians(latitude1);
        var p2 = Math.toRadians(latitude2);
        var dp = p2 - p1;
        var dl = Math.toRadians(longitude2 - longitude1);
        var a = Math.sin(dp / 2) * Math.sin(dp / 2) + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * EARTH_RADIUS_M * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    /** Whether a distance is inside the radius. Exactly on the edge counts as inside. */
    static boolean inside(double distanceMetres, double radiusMetres) {
        return distanceMetres <= radiusMetres;
    }
}
