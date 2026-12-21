package org.geolatte.geom.benchmark;

import org.geolatte.geom.G2D;
import org.geolatte.geom.Geometry;
import org.geolatte.geom.LinearRing;
import org.geolatte.geom.Polygon;
import org.geolatte.geom.PositionSequenceBuilder;
import org.geolatte.geom.PositionSequenceBuilders;
import org.geolatte.geom.crs.CoordinateReferenceSystems;

import java.util.List;
import java.util.Random;

/**
 * The test shapes in longitude and latitude. As for {@link Shapes}: each shape depends only on its arguments, and an
 * existing shape must not change.
 */
public final class GeographicShapes {

    private GeographicShapes() {
    }

    /**
     * A pair of polygons
     */
    public enum Pair {
        /**
         * Two wavy polygons of about 2 degrees across with a noisy boundary, which overlap. Their coordinates have
         * no special values.
         */
        NOISY {
            @Override
            public List<Geometry<G2D>> create(int n) {
                return List.of(wavy(n, 5e-4, 4.4, 50.8, 42), wavy(n, 5e-4, 4.7, 50.9, 43));
            }
        },
        /**
         * Two tiles of one degree that share an edge on the meridian of 5 degrees, and have an edge on the equator.
         * Their sides have vertices at regular steps; the steps of the two tiles on the shared edge differ. Data on
         * a grid of degrees has many vertices that lie exactly on the edges of the other shape.
         */
        TILES {
            @Override
            public List<Geometry<G2D>> create(int n) {
                int k = Math.max(4, n / 4);
                return List.of(tile(4, 0, k, k, k), tile(5, 0, k, k, Math.max(3, 3 * k / 4)));
            }
        };

        /**
         * @param n the approximate number of vertices of each shape
         */
        public abstract List<Geometry<G2D>> create(int n);
    }

    /**
     * A polygon with a radius of about 1 degree, and waves of amplitude 0.2 and 0.05 degrees
     *
     * @param noise the standard deviation of the noise on the radius, in degrees
     */
    public static Polygon<G2D> wavy(int n, double noise, double lon, double lat, long seed) {
        Random random = new Random(seed);
        double[] xs = new double[n], ys = new double[n];
        for (int i = 0; i < n; i++) {
            double t = 2 * Math.PI * i / n;
            double r = 1 + 0.2 * StrictMath.sin(5 * t) + 0.05 * StrictMath.sin(37 * t) + noise * random.nextGaussian();
            xs[i] = lon + r * StrictMath.cos(t);
            ys[i] = lat + r * StrictMath.sin(t);
        }
        return polygon(xs, ys, n);
    }

    /**
     * The tile from (lon, lat) to (lon + 1, lat + 1), with the given numbers of steps on its bottom and top sides,
     * its right side and its left side
     */
    public static Polygon<G2D> tile(double lon, double lat, int horizontal, int right, int left) {
        int n = 2 * horizontal + right + left;
        double[] xs = new double[n], ys = new double[n];
        int j = 0;
        for (int i = 0; i < horizontal; i++, j++) {
            xs[j] = lon + (double) i / horizontal;
            ys[j] = lat;
        }
        for (int i = 0; i < right; i++, j++) {
            xs[j] = lon + 1;
            ys[j] = lat + (double) i / right;
        }
        for (int i = 0; i < horizontal; i++, j++) {
            xs[j] = lon + 1 - (double) i / horizontal;
            ys[j] = lat + 1;
        }
        for (int i = 0; i < left; i++, j++) {
            xs[j] = lon;
            ys[j] = lat + 1 - (double) i / left;
        }
        return polygon(xs, ys, n);
    }

    // counterclockwise: the interior is to the left
    private static Polygon<G2D> polygon(double[] xs, double[] ys, int n) {
        PositionSequenceBuilder<G2D> builder = PositionSequenceBuilders.fixedSized(n + 1, G2D.class);
        for (int i = 0; i < n; i++) builder.add(xs[i], ys[i]);
        builder.add(xs[0], ys[0]);
        return new Polygon<>(new LinearRing<>(builder.toPositionSequence(), CoordinateReferenceSystems.WGS84));
    }
}
