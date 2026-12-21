package org.geolatte.geom.benchmark;

import org.geolatte.geom.C2D;
import org.geolatte.geom.Geometry;
import org.geolatte.geom.cga.exact.OrientationBenchmark;
import org.geolatte.geom.cga.DelaunayTriangulation;
import org.geolatte.geom.cga.Grid;
import org.geolatte.geom.jts.JTS;
import org.locationtech.jts.algorithm.CGAlgorithmsDD;
import org.locationtech.jts.io.ByteOrderValues;
import org.locationtech.jts.io.WKBWriter;
import org.locationtech.jts.operation.buffer.BufferOp;
import org.locationtech.jts.operation.overlayng.OverlayNG;
import org.locationtech.jts.operation.overlayng.OverlayNGRobust;
import org.locationtech.jts.operation.relateng.RelateNG;
import org.locationtech.jts.operation.relateng.RelatePredicate;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.IntPredicate;

/**
 * Writes the shapes of the benchmarks to a folder, so that benchmarks in other languages (GEOS, CGAL) time exactly the
 * same input. See benchmarks/native.
 *
 * <p>Writes one WKB file (little endian, 2D) per geometry, and {@code cases.txt} with one line per case:
 * <pre>
 *   overlay SMOOTH 1000 a=overlay-SMOOTH-1000-a.wkb b=... intersection=&lt;area&gt; union=&lt;area&gt; grid=&lt;area&gt;
 * </pre>
 * The expected answers come from JTS, except the number of Delaunay triangles, which comes from GeoLatte because JTS
 * is not exact there.
 *
 * <p>Usage: {@code ExportShapes <folder> [quick]}; quick writes only the cases of 1000 vertices.
 */
public final class ExportShapes {

    private static final String GRID = "0.001"; // the grid of OverlayBenchmark

    private ExportShapes() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length < 1) {
            System.err.println("Usage: ExportShapes <folder> [quick]");
            System.exit(2);
        }
        Path dir = Path.of(args[0]);
        boolean quick = args.length > 1 && args[1].equals("quick");
        IntPredicate size = n -> !quick || n == 1000;
        Files.createDirectories(dir);
        try (PrintWriter cases = new PrintWriter(Files.newBufferedWriter(dir.resolve("cases.txt")))) {
            Export export = new Export(dir, cases);
            for (int n : new int[]{1000, 10000, 100000}) {
                if (!size.test(n)) continue;
                for (Shapes.Pair pair : Shapes.Pair.values()) export.pair(pair, n);
                for (DelaunayBenchmark.Input input : DelaunayBenchmark.Input.values()) export.delaunay(input, n);
            }
            for (int n : new int[]{1000, 10000}) {
                if (!size.test(n)) continue;
                for (BufferBenchmark.Input input : BufferBenchmark.Input.values()) export.buffer(input, n);
            }
            for (int n : new int[]{10, 1000, 100000}) {
                if (size.test(n)) export.wkb(n);
            }
            for (OrientationBenchmark.Kind kind : OrientationBenchmark.Kind.values()) export.orientation(kind);
        }
        System.out.println("Shapes written to " + dir.toAbsolutePath());
    }

    private record Export(Path dir, PrintWriter cases) {

        void pair(Shapes.Pair pair, int n) throws IOException {
            List<Geometry<C2D>> shapes = pair.create(n);
            var a = JtsShapes.of(shapes.get(0));
            var b = JtsShapes.of(shapes.get(1));
            String name = "pair-" + pair + "-" + n;
            line("overlay", pair, n,
                    "a=" + write(name + "-a", a),
                    "b=" + write(name + "-b", b),
                    "intersection=" + number(OverlayNGRobust.overlay(a, b, OverlayNG.INTERSECTION).getArea()),
                    "union=" + number(OverlayNGRobust.overlay(a, b, OverlayNG.UNION).getArea()),
                    "grid=" + number(OverlayNG.overlay(a, b, OverlayNG.INTERSECTION,
                            JTS.toPrecisionModel(Grid.fixed(GRID))).getArea()),
                    "gridsize=" + GRID);
            line("relate", pair, n,
                    "a=" + name + "-a.wkb",
                    "b=" + name + "-b.wkb",
                    "matrix=" + RelateNG.relate(a, b),
                    "intersects=" + RelateNG.relate(a, b, RelatePredicate.intersects()));
        }

        void delaunay(DelaunayBenchmark.Input input, int n) throws IOException {
            Geometry<C2D> points = input == DelaunayBenchmark.Input.GRID
                    ? Shapes.gridPoints(n) : Shapes.randomPoints(n, 3);
            line("delaunay", input, n,
                    "points=" + write("delaunay-" + input + "-" + n, JtsShapes.of(points)),
                    "triangles=" + DelaunayTriangulation.of(points).getNumTriangles());
        }

        void buffer(BufferBenchmark.Input input, int n) throws IOException {
            var geometry = JtsShapes.of(input.create(n));
            line("buffer", input, n,
                    "input=" + write("buffer-" + input + "-" + n, geometry),
                    "distance=" + number(input.distance),
                    "area=" + number(BufferOp.bufferOp(geometry, input.distance).getArea()));
        }

        void wkb(int n) throws IOException {
            // the geometry of WkbBenchmark
            line("wkb", "WAVY", n, "input=" + write("wkb-" + n, JtsShapes.of(Shapes.wavy(n, 0.5, 500000, 200000, 42))));
        }

        void orientation(OrientationBenchmark.Kind kind) throws IOException {
            double[] t = OrientationBenchmark.triangles(kind);
            ByteBuffer coordinates = ByteBuffer.allocate(8 * t.length).order(ByteOrder.LITTLE_ENDIAN);
            StringBuilder signs = new StringBuilder();
            for (int k = 0; k < t.length; k += 6) {
                signs.append("-0+".charAt(1 + CGAlgorithmsDD.orientationIndex(t[k], t[k + 1], t[k + 2], t[k + 3],
                        t[k + 4], t[k + 5])));
            }
            for (double d : t) coordinates.putDouble(d);
            String file = "orientation-" + kind + ".bin";
            Files.write(dir.resolve(file), coordinates.array());
            line("orientation", kind, t.length / 6, "triangles=" + file, "signs=" + signs);
        }

        private String write(String name, org.locationtech.jts.geom.Geometry geometry) throws IOException {
            String file = name + ".wkb";
            Files.write(dir.resolve(file), new WKBWriter(2, ByteOrderValues.LITTLE_ENDIAN).write(geometry));
            return file;
        }

        private void line(String kind, Object name, int n, String... values) {
            cases.println(kind + " " + name + " " + n + " " + String.join(" ", values));
        }

        private static String number(double value) {
            // enough digits to read back the same double
            return String.format(Locale.ROOT, "%.17g", value);
        }
    }
}
