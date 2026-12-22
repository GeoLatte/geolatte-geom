package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.Geometry;
import org.geolatte.geom.crs.*;
import org.geolatte.geom.geodesic.Constants;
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

    final double a;
    final double f;
    final Geodesic geodesic;
    /** The radius of the sphere for {@code EarthModel.SPHERE}: the mean radius (2a + b)/3. */
    final double sphereRadius;
    /** Degrees per CRS unit: 1 for degrees. */
    final double lonScale, latScale;

    private Frame(double a, double f, double lonScale, double latScale) {
        this.a = a;
        this.f = f;
        this.geodesic = new Geodesic(a, f);
        this.sphereRadius = (2 * a + a * (1 - f)) / 3;
        this.lonScale = lonScale;
        this.latScale = latScale;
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
        int lon = geographic.getAxis(0).getNormalOrder() == 0 ? 0 : 1;
        double lonScale = 180 / ((AngularUnit) geographic.getAxis(lon).getUnit()).getHalfTurn();
        double latScale = 180 / ((AngularUnit) geographic.getAxis(1 - lon).getUnit()).getHalfTurn();
        return CACHE.computeIfAbsent(new Key(a, f, lonScale, latScale), k -> new Frame(k.a, k.f, k.lonScale, k.latScale));
    }

    /**
     * Returns the frame of a geometry for a topological operation, which requires a CRS in degrees: converting
     * another angular unit is not exact, and would move the vertices.
     *
     * @throws IllegalArgumentException if the CRS is not geographic, or its unit is not the degree
     */
    static Frame forTopology(Geometry<?> geometry) {
        Frame frame = of(geometry);
        if (frame.lonScale != 1 || frame.latScale != 1) {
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
        double degrees = lat * latScale;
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
        double degrees = lon * lonScale;
        if (!Double.isFinite(degrees)) {
            throw new IllegalArgumentException("Longitude is not finite: " + lon);
        }
        return degrees;
    }

    private record Key(double a, double f, double lonScale, double latScale) {}
}
