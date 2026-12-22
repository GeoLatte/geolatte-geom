package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.geodesic.GeodesicData;
import org.geolatte.geom.geodesic.GeodesicLine;
import org.geolatte.geom.geodesic.GeodesicMask;

/**
 * Densifies geometries along geodesics, so that edges interpreted as great elliptic arcs stay within a given
 * distance of the geodesics between the original vertices.
 *
 * <h2>The bound</h2>
 *
 * <p>Let a, b and e² be the semi-axes and the squared eccentricity of an oblate ellipsoid. A great elliptic arc of
 * length s and the geodesic with the same endpoints are at most</p>
 *
 * <pre>    Y(s) = (e² a² / 2b) &middot; (sec(s / 2b) &minus; 1)</pre>
 *
 * <p>apart, for s &lt; &pi;b. The derivation is in {@code docs/geographic-measures.md}: the geodesic curvature of a
 * great ellipse is at most k = e² / (2a(1 &minus; e²)<sup>3/2</sup>), the Gaussian curvature of the ellipsoid at
 * most 1/b², and a comparison argument for the separation between a geodesic and a curve with bounded geodesic
 * curvature gives Y(s). The bound is first order in the separation; the neglected terms are below 10<sup>&minus;5</sup>
 * of it. On WGS 84, e²a²/2b = 21 420.7 m, so Y = 6.6 mm for 10 km, 0.66 m for 100 km and 66 m for 1 000 km. It is
 * within 1% of the largest separation measured on random edges up to 3 000 km.</p>
 *
 * <h2>The densification</h2>
 *
 * <p>For a maximum deviation t, every edge whose geodesic is longer than the length s<sub>max</sub> with
 * Y(s<sub>max</sub>) = t' is divided into n = &lceil;s / s<sub>max</sub>&rceil; pieces of equal geodesic length, by
 * vertices on the geodesic. Each piece is a sub-arc of the geodesic, so it is itself a geodesic, and its great
 * elliptic arc lies within Y(s/n) &le; t' of it. The margin t &minus; t' covers the error of the inserted vertices:
 * t' = (t &minus; 100 nm) / 1.01, where 100 nm bounds the error of the computed positions (15 nm) and their rounding
 * to doubles, and the factor 1.01 the neglected higher-order terms.</p>
 *
 * <p>The original vertices are kept unchanged. Inserted longitudes are normalized to [&minus;180&deg;, 180&deg;].
 * Heights and measures are interpolated linearly along the geodesic. For a sphere (flattening 0), great elliptic
 * arcs are geodesics, and nothing is inserted.</p>
 */
public final class GeodesicDensifier {

    /** The smallest maximum deviation accepted, in metres. */
    public static final double MIN_DEVIATION = 1e-6;

    private static final double VERTEX_ERROR = 1e-7;
    private static final double HIGHER_ORDER_MARGIN = 1.01;

    private GeodesicDensifier() {
    }

    /**
     * Returns an upper bound on the distance between the great elliptic arc and the geodesic of an edge.
     *
     * @param length the geodesic length of the edge, in metres
     * @param a the semi-major axis, in metres
     * @param f the flattening, at least 0
     * @return the bound in metres, or infinity for edges of length &pi;b or more
     */
    public static double maxSeparation(double length, double a, double f) {
        checkFlattening(f);
        if (f == 0 || length <= 0) return 0;
        double b = a * (1 - f), e2 = f * (2 - f);
        double x = length / (2 * b);
        if (x >= Math.PI / 2) return Double.POSITIVE_INFINITY;
        // sec x - 1 = 2 sin²(x/2) / cos x, without cancellation for small x
        double h = Math.sin(x / 2);
        return e2 * a * a / (2 * b) * (2 * h * h / Math.cos(x));
    }

    /**
     * Returns the largest edge length for which {@link #maxSeparation(double, double, double)} is at most the
     * specified deviation.
     *
     * @param deviation the deviation, in metres
     * @param a the semi-major axis, in metres
     * @param f the flattening, at least 0
     * @return the edge length in metres; infinity for a sphere
     */
    public static double maxEdgeLength(double deviation, double a, double f) {
        checkFlattening(f);
        if (f == 0) return Double.POSITIVE_INFINITY;
        double b = a * (1 - f), e2 = f * (2 - f);
        double y = deviation / (e2 * a * a / (2 * b));
        // the x with sec x - 1 = y: sin²(x/2) = y / (2(1 + y)), without cancellation for small y
        return 4 * b * Math.asin(Math.sqrt(y / (2 * (1 + y))));
    }

    /**
     * Densifies a geometry: see the class documentation.
     *
     * @param geometry a geometry with a geographic coordinate reference system
     * @param maxDeviation the maximum deviation in metres, at least {@link #MIN_DEVIATION}
     * @return a geometry of the same type and coordinate reference system; the geometry itself if no vertex is
     * inserted
     * @throws IllegalArgumentException if {@code maxDeviation} is less than {@link #MIN_DEVIATION} or not finite, if
     *                                  the ellipsoid is prolate, or if a coordinate is invalid
     */
    public static <P extends Position, G extends Geometry<P>> G densify(G geometry, double maxDeviation) {
        if (!(maxDeviation >= MIN_DEVIATION && maxDeviation < Double.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("Maximum deviation must be at least " + MIN_DEVIATION
                    + " m and finite: " + maxDeviation);
        }
        Frame frame = Frame.of(geometry);
        double reduced = (maxDeviation - VERTEX_ERROR) / HIGHER_ORDER_MARGIN;
        double maxLength = maxEdgeLength(reduced, frame.a, frame.f);
        return new Densifier(frame, maxLength).densify(geometry);
    }

    private static void checkFlattening(double f) {
        if (!(f >= 0)) throw new IllegalArgumentException("Prolate ellipsoids are not supported: f = " + f);
    }

    private record Densifier(Frame frame, double maxLength) {

        @SuppressWarnings("unchecked")
            <P extends Position, G extends Geometry<P>> G densify(G geometry) {
                if ( geometry.isEmpty() || geometry instanceof Point ) {
                    return geometry;
                }
                if ( geometry instanceof LineString ) {
                    PositionSequence<P> positions = geometry.getPositions();
                    PositionSequence<P> densified = densify(
                            positions, geometry.getCoordinateReferenceSystem()
                                    .getPositionClass()
                    );
                    if ( densified == positions ) {
                        return geometry;
                    }
                    return (G) Geometries.mkGeometry(
                            geometry.getClass(), densified,
                            geometry.getCoordinateReferenceSystem()
                    );
                }
                if ( geometry instanceof Polygon<P> polygon ) {
                    LinearRing<P>[] rings = polygon.components();
                    boolean changed = false;
                    for ( int i = 0; i < rings.length; i++ ) {
                        LinearRing<P> ring = densify( rings[i] );
                        changed |= ring != rings[i];
                        rings[i] = ring;
                    }
                    return changed ? (G) Geometries.mkPolygon( rings ) : geometry;
                }
                AbstractGeometryCollection<P, ?> collection = (AbstractGeometryCollection<P, ?>) geometry;
                Geometry<P>[] elements = collection.components();
                boolean changed = false;
                for ( int i = 0; i < elements.length; i++ ) {
                    Geometry<P> element = densify( elements[i] );
                    changed |= element != elements[i];
                    elements[i] = element;
                }
                return changed ? (G) Geometries.mkGeometry( geometry.getClass(), elements ) : geometry;
            }

            <P extends Position> PositionSequence<P> densify(PositionSequence<P> positions, Class<P> positionClass) {
                int n = positions.size();
                int dim = positions.getCoordinateDimension();
                double[] c0 = new double[Math.max( 2, dim )], c1 = new double[c0.length], c = new double[c0.length];
                PositionSequenceBuilder<P> builder = null;
                positions.getCoordinates( 0, c0 );
                double lon0 = frame.longitude( c0[0] ), lat0 = frame.latitude( c0[1] );
                for ( int i = 1; i < n; i++ ) {
                    positions.getCoordinates( i, c1 );
                    double lon1 = frame.longitude( c1[0] ), lat1 = frame.latitude( c1[1] );
                    GeodesicLine line = frame.geodesic.InverseLine(
                            lat0, lon0, lat1, lon1,
                            GeodesicMask.LATITUDE | GeodesicMask.LONGITUDE | GeodesicMask.DISTANCE_IN
                    );
                    double length = line.Distance();
                    int pieces = length > maxLength ? (int) Math.ceil( length / maxLength ) : 1;
                    if ( pieces > 1 && builder == null ) {
                        builder = PositionSequenceBuilders.variableSized( positionClass );
                        for ( int j = 0; j < i; j++ ) {
                            builder.add( positions.getPositionN( j ) );
                        }
                    }
                    if ( builder != null ) {
                        for ( int k = 1; k < pieces; k++ ) {
                            double fraction = (double) k / pieces;
                            GeodesicData r = line.Position(
                                    length * fraction,
                                    GeodesicMask.LATITUDE | GeodesicMask.LONGITUDE
                            );
                            c[0] = r.lon2 / frame.toDegrees;
                            c[1] = r.lat2 / frame.toDegrees;
                            for ( int d = 2; d < dim; d++ ) {
                                c[d] = c0[d] + (c1[d] - c0[d]) * fraction;
                            }
                            builder.add( c );
                        }
                        builder.add( positions.getPositionN( i ) );
                    }
                    System.arraycopy( c1, 0, c0, 0, c0.length );
                    lon0 = lon1;
                    lat0 = lat1;
                }
                return builder == null ? positions : builder.toPositionSequence();
            }
        }
}
