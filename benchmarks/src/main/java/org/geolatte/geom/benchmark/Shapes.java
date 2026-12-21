package org.geolatte.geom.benchmark;

import org.geolatte.geom.C2D;
import org.geolatte.geom.Geometries;
import org.geolatte.geom.Geometry;
import org.geolatte.geom.LinearRing;
import org.geolatte.geom.MultiPoint;
import org.geolatte.geom.Polygon;
import org.geolatte.geom.PositionSequenceBuilder;
import org.geolatte.geom.PositionSequenceBuilders;
import org.geolatte.geom.crs.CoordinateReferenceSystem;
import org.geolatte.geom.crs.CoordinateReferenceSystems;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The test shapes. Each shape depends only on its arguments (the random generators have fixed seeds, and StrictMath
 * gives the same result on every computer), so every run and every version of the library gets the same coordinates.
 *
 * <p>Do not change an existing shape: that makes new results incomparable with old ones. Add a new one instead.</p>
 */
public final class Shapes {

    public static final CoordinateReferenceSystem<C2D> CRS = CoordinateReferenceSystems.PROJECTED_2D_METER;

    private Shapes() {
    }

    /**
     * A pair of shapes that overlap
     */
    public enum Pair {
        /**
         * Two nearly smooth stars with 7 points, which cross only a few times: the shapes of the overlay table in
         * docs/exact-cga.md
         */
        SMOOTH {
            @Override
            public List<Geometry<C2D>> create(int n) {
                // the table used one random generator for all sizes; here each size starts again
                Random random = new Random(1);
                return List.of(sevenStar(random, 152000, 212000, 100, n), sevenStar(random, 152030, 212010, 100, n));
            }
        },
        /**
         * Two wavy polygons with a noisy boundary, which cross more often
         */
        NOISY {
            @Override
            public List<Geometry<C2D>> create(int n) {
                return List.of(wavy(n, 0.5, 500000, 200000, 42), wavy(n, 0.5, 500300, 200120, 43));
            }
        },
        /**
         * Many small separate squares (n / 4 of them, so about n vertices) and a star of 1,000 vertices over them. Small
         * rings need other data structures than big ones.
         */
        SQUARES {
            @Override
            public List<Geometry<C2D>> create(int n) {
                int side = (int) Math.round(Math.sqrt(n / 4.0));
                return List.of(squares(side), sevenStar(new Random(1), 152000 + side, 212000 + side, 0.8 * side, 1000));
            }
        };

        /**
         * @param n the approximate number of vertices of the first shape
         */
        public abstract List<Geometry<C2D>> create(int n);
    }

    private static Polygon<C2D> sevenStar(Random random, double cx, double cy, double radius, int n) {
        double[] xs = new double[n], ys = new double[n];
        double[] angles = new double[n];
        for (int i = 0; i < n; i++) angles[i] = 2 * Math.PI * (i + 0.3 * random.nextDouble()) / n;
        for (int i = 0; i < n; i++) {
            double r = radius * (0.9 + 0.05 * StrictMath.sin(7 * angles[i]) + 0.0005 * random.nextDouble());
            xs[i] = cx + r * StrictMath.cos(angles[i]);
            ys[i] = cy + r * StrictMath.sin(angles[i]);
        }
        return polygon(xs, ys);
    }

    /**
     * A polygon with radius about 1,000 and waves of amplitude 200 and 50
     *
     * @param noise the standard deviation of the noise on the radius; 0 gives a smooth polygon
     */
    public static Polygon<C2D> wavy(int n, double noise, double cx, double cy, long seed) {
        Random random = new Random(seed);
        double[] xs = new double[n], ys = new double[n];
        for (int i = 0; i < n; i++) {
            double t = 2 * Math.PI * i / n;
            double r = 1000 + 200 * StrictMath.sin(5 * t) + 50 * StrictMath.sin(37 * t) + noise * random.nextGaussian();
            xs[i] = cx + r * StrictMath.cos(t);
            ys[i] = cy + r * StrictMath.sin(t);
        }
        return polygon(xs, ys);
    }

    private static Geometry<C2D> squares(int side) {
        List<Polygon<C2D>> squares = new ArrayList<>(side * side);
        for (int i = 0; i < side; i++) {
            for (int j = 0; j < side; j++) {
                double x = 152000 + i * 2 + 0.1, y = 212000 + j * 2 + 0.1;
                squares.add(polygon(new double[]{x, x + 1.5, x + 1.5, x}, new double[]{y, y, y + 1.5, y + 1.5}));
            }
        }
        return Geometries.mkMultiPolygon(squares);
    }

    /**
     * Random points in a square of 2,000 by 2,000
     */
    public static MultiPoint<C2D> randomPoints(int n, long seed) {
        Random random = new Random(seed);
        double[] xs = new double[n], ys = new double[n];
        for (int i = 0; i < n; i++) {
            xs[i] = 152000 + 2000 * random.nextDouble();
            ys[i] = 212000 + 2000 * random.nextDouble();
        }
        return points(xs, ys);
    }

    /**
     * About n points on a square grid: every four neighbours lie on one circle, which is the hard case for Delaunay
     */
    public static MultiPoint<C2D> gridPoints(int n) {
        int side = (int) Math.round(Math.sqrt(n));
        double[] xs = new double[side * side], ys = new double[side * side];
        for (int i = 0; i < side; i++) {
            for (int j = 0; j < side; j++) {
                xs[i * side + j] = 152000 + i;
                ys[i * side + j] = 212000 + j;
            }
        }
        return points(xs, ys);
    }

    private static MultiPoint<C2D> points(double[] xs, double[] ys) {
        PositionSequenceBuilder<C2D> builder = PositionSequenceBuilders.fixedSized(xs.length, C2D.class);
        for (int i = 0; i < xs.length; i++) builder.add(xs[i], ys[i]);
        return Geometries.mkMultiPoint(builder.toPositionSequence(), CRS);
    }

    private static Polygon<C2D> polygon(double[] xs, double[] ys) {
        int n = xs.length;
        PositionSequenceBuilder<C2D> builder = PositionSequenceBuilders.fixedSized(n + 1, C2D.class);
        for (int i = 0; i <= n; i++) builder.add(xs[i % n], ys[i % n]);
        return new Polygon<>(new LinearRing<>(builder.toPositionSequence(), CRS));
    }
}
