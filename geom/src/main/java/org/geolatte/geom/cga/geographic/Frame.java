package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.Geometry;
import org.geolatte.geom.crs.*;
import org.geolatte.geom.geodesic.Constants;
import org.geolatte.geom.geodesic.GeoMath;
import org.geolatte.geom.geodesic.Geodesic;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The ellipsoid and the angular unit of a geographic coordinate reference system: what the measures need to know
 * about the CRS of a geometry.
 *
 * <ul>
 *   <li>The ellipsoid is the one of the CRS's datum. A CRS without a datum (for example a generic geographic CRS
 *   made with {@link CoordinateReferenceSystems#mkGeographic(AngularUnit)}) uses the WGS 84 ellipsoid, as PostGIS
 *   and GeoJSON do.</li>
 *   <li>Coordinates in another angular unit than the degree (the grad of NTF (Paris), for example) are converted to
 *   degrees with the unit's conversion factor.</li>
 *   <li>For a compound CRS, the geographic base CRS is used; heights and measures play no role.</li>
 * </ul>
 */
final class Frame {

    private static final Map<Key, Frame> CACHE = new ConcurrentHashMap<>();

    /** The relative tolerance within which a unit's conversion factor is taken to be exactly that of a degree. */
    private static final double DEGREE_TOLERANCE = 1e-10;

    final double a;
    final double f;
    final Geodesic geodesic;
    /** The radius of the sphere for {@code EarthModel.SPHERE}: the mean radius (2a + b)/3. */
    final double sphereRadius;
    /** Degrees per CRS unit: 1 for degrees. */
    final double toDegrees;

    private Frame(double a, double f, double toDegrees) {
        this.a = a;
        this.f = f;
        this.geodesic = new Geodesic(a, f);
        this.sphereRadius = (2 * a + a * (1 - f)) / 3;
        this.toDegrees = toDegrees;
    }

    static Frame of(Geometry<?> geometry) {
        return of(geometry.getCoordinateReferenceSystem());
    }

    static Frame of(CoordinateReferenceSystem<?> crs) {
        CoordinateReferenceSystem<?> base = crs instanceof CompoundCoordinateReferenceSystem
                ? ((CompoundCoordinateReferenceSystem<?>) crs).getBase()
                : crs;
        if (!(base instanceof GeographicCoordinateReferenceSystem)) {
            throw new IllegalArgumentException("Not a geographic coordinate reference system: " + crs);
        }
        GeographicCoordinateReferenceSystem<?> geographic = (GeographicCoordinateReferenceSystem<?>) base;
        double a = Constants.WGS84_a, f = Constants.WGS84_f;
        Datum datum = geographic.getDatum();
        if (datum != null && datum.getEllipsoid() != null) {
            Ellipsoid ellipsoid = datum.getEllipsoid();
            a = ellipsoid.getSemiMajorAxis();
            double inverseFlattening = ellipsoid.getInverseFlattening();
            f = inverseFlattening == 0 ? 0 : 1 / inverseFlattening;
        }
        double toDegrees = 1;
        Unit unit = geographic.getUnit();
        if (unit != null && unit.isAngular()) {
            double scale = unit.getConversionFactor() * GeoMath.RADIANS_TO_DEGREES;
            if (Math.abs(scale - 1) > DEGREE_TOLERANCE) toDegrees = scale;
        }
        return CACHE.computeIfAbsent(new Key(a, f, toDegrees), k -> new Frame(k.a, k.f, k.toDegrees));
    }

    /**
     * Returns the frame of a geometry for a topological operation, which requires a CRS in degrees: converting
     * another angular unit is not exact, and would move the vertices.
     *
     * @throws IllegalArgumentException if the CRS is not geographic, or its unit is not the degree
     */
    static Frame forTopology(Geometry<?> geometry) {
        Frame frame = of(geometry);
        if (frame.toDegrees != 1) {
            throw new IllegalArgumentException("Topological operations require a geographic CRS in degrees: "
                    + geometry.getCoordinateReferenceSystem());
        }
        return frame;
    }

    /**
     * Converts a latitude in CRS units to degrees, and checks it.
     *
     * @throws IllegalArgumentException if the latitude is not finite or not in [-90°, 90°]
     */
    double latitude(double lat) {
        double degrees = lat * toDegrees;
        if (!(Math.abs(degrees) <= 90)) {
            throw new IllegalArgumentException("Latitude not in [-90, 90] degrees: " + lat);
        }
        return degrees;
    }

    /**
     * Converts a longitude in CRS units to degrees, and checks it.
     *
     * @throws IllegalArgumentException if the longitude is not finite
     */
    double longitude(double lon) {
        double degrees = lon * toDegrees;
        if (!Double.isFinite(degrees)) {
            throw new IllegalArgumentException("Longitude is not finite: " + lon);
        }
        return degrees;
    }

    private static final class Key {
        final double a, f, toDegrees;

        Key(double a, double f, double toDegrees) {
            this.a = a;
            this.f = f;
            this.toDegrees = toDegrees;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Key)) return false;
            Key k = (Key) o;
            return Double.compare(a, k.a) == 0 && Double.compare(f, k.f) == 0
                    && Double.compare(toDegrees, k.toDegrees) == 0;
        }

        @Override
        public int hashCode() {
            return Double.hashCode(a) * 31 * 31 + Double.hashCode(f) * 31 + Double.hashCode(toDegrees);
        }
    }
}
