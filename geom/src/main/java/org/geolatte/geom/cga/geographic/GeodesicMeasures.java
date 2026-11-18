package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.GeographicGeometryOperations.EarthModel;
import org.geolatte.geom.geodesic.Accumulator;
import org.geolatte.geom.geodesic.GeoMath;
import org.geolatte.geom.geodesic.GeodesicMask;
import org.geolatte.geom.geodesic.Pair;

/**
 * Lengths and distances of geometries with a geographic coordinate reference system, on the ellipsoid of the CRS
 * or on a sphere (see {@link EarthModel}).
 *
 * <p>On the ellipsoid, the length of an edge is the geodesic distance between its vertices, computed with the
 * vendored GeographicLib ({@link org.geolatte.geom.geodesic.Geodesic}) to within 15 nm. The lengths are summed in
 * double-double arithmetic ({@link Accumulator}), so the sum adds no error worth mentioning.</p>
 *
 * <p>On the sphere, the length of an edge is the mean radius (2a + b)/3 times the angle between the surface normals
 * of its vertices, (cos&phi; cos&lambda;, cos&phi; sin&lambda;, sin&phi;) with geodetic latitude &phi;. The angle is
 * computed as atan2(|n<sub>1</sub> &times; n<sub>2</sub>|, n<sub>1</sub> &middot; n<sub>2</sub>), which is accurate
 * for all angles.</p>
 *
 * <p>Coordinates are validated: a latitude outside [&minus;90&deg;, 90&deg;], or a NaN or infinite coordinate,
 * throws an {@code IllegalArgumentException}.</p>
 */
public final class GeodesicMeasures {

    private GeodesicMeasures() {
    }

    /**
     * Returns the length of a geometry: the sum of the lengths of the edges of its line strings and rings.
     *
     * @param geometry a geometry with a geographic coordinate reference system
     * @param model the model of the earth
     * @return the length in metres; 0 for an empty geometry, or one without edges
     */
    public static double length(Geometry<?> geometry, EarthModel model) {
        Frame frame = Frame.of(geometry);
        Accumulator sum = new Accumulator(0);
        add(geometry, frame, model, sum, new double[Math.max(2, geometry.getCoordinateDimension())]);
        return sum.Sum();
    }

    /**
     * Returns the distance between two points.
     *
     * @param point a point with a geographic coordinate reference system
     * @param other a point with the same coordinate reference system
     * @param model the model of the earth
     * @return the distance in metres, or NaN if a point is empty
     */
    public static double distance(Point<?> point, Point<?> other, EarthModel model) {
        if (point.isEmpty() || other.isEmpty()) return Double.NaN;
        Frame frame = Frame.of(point);
        Position p = point.getPosition(), q = other.getPosition();
        return distance(frame, model,
                frame.longitude(p.getCoordinate(0)), frame.latitude(p.getCoordinate(1)),
                frame.longitude(q.getCoordinate(0)), frame.latitude(q.getCoordinate(1)));
    }

    private static void add(Geometry<?> geometry, Frame frame, EarthModel model, Accumulator sum, double[] c) {
        if (geometry.isEmpty()) return;
        if (geometry instanceof LineString) {
            add(geometry.getPositions(), frame, model, sum, c);
        } else if (geometry instanceof Polygon) {
            Polygon<?> polygon = (Polygon<?>) geometry;
            add(polygon.getExteriorRing().getPositions(), frame, model, sum, c);
            for (int i = 0; i < polygon.getNumInteriorRing(); i++) {
                add(polygon.getInteriorRingN(i).getPositions(), frame, model, sum, c);
            }
        } else if (geometry instanceof AbstractGeometryCollection) {
            AbstractGeometryCollection<?, ?> collection = (AbstractGeometryCollection<?, ?>) geometry;
            for (int i = 0; i < collection.getNumGeometries(); i++) {
                add(collection.getGeometryN(i), frame, model, sum, c);
            }
        }
    }

    private static void add(PositionSequence<?> positions, Frame frame, EarthModel model, Accumulator sum,
                            double[] c) {
        int n = positions.size();
        if (n == 0) return;
        positions.getCoordinates(0, c);
        double lon0 = frame.longitude(c[0]), lat0 = frame.latitude(c[1]);
        for (int i = 1; i < n; i++) {
            positions.getCoordinates(i, c);
            double lon = frame.longitude(c[0]), lat = frame.latitude(c[1]);
            sum.Add(distance(frame, model, lon0, lat0, lon, lat));
            lon0 = lon;
            lat0 = lat;
        }
    }

    /**
     * The distance between two points given in degrees (checked).
     */
    static double distance(Frame frame, EarthModel model, double lon1, double lat1, double lon2, double lat2) {
        if (model == EarthModel.SPHERE) {
            return frame.sphereRadius * centralAngle(lon1, lat1, lon2, lat2);
        }
        return frame.geodesic.Inverse(lat1, lon1, lat2, lon2, GeodesicMask.DISTANCE).s12;
    }

    /**
     * The angle in radians between the surface normals at two points given in degrees.
     */
    static double centralAngle(double lon1, double lat1, double lon2, double lat2) {
        Pair p = new Pair();
        GeoMath.sincosd(p, lat1);
        double sphi1 = p.first, cphi1 = p.second;
        GeoMath.sincosd(p, lat2);
        double sphi2 = p.first, cphi2 = p.second;
        // the longitude difference, reduced exactly (AngDiff), so the angle does not depend on the wrapping
        GeoMath.AngDiff(p, lon1, lon2);
        double dlon = p.first + p.second;
        GeoMath.sincosd(p, dlon);
        double sdlon = p.first, cdlon = p.second;
        // n1 = (cphi1, 0, sphi1), n2 = (cphi2 cdlon, cphi2 sdlon, sphi2) in a frame rotated to lon1
        double x2 = cphi2 * cdlon, y2 = cphi2 * sdlon;
        double cx = -sphi1 * y2, cy = sphi1 * x2 - cphi1 * sphi2, cz = cphi1 * y2;
        double cross = Math.sqrt(cx * cx + cy * cy + cz * cz);
        double dot = cphi1 * x2 + sphi1 * sphi2;
        return StrictMath.atan2(cross, dot);
    }
}
