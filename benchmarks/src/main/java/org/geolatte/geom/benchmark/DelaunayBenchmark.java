package org.geolatte.geom.benchmark;

import org.geolatte.geom.C2D;
import org.geolatte.geom.Geometry;
import org.geolatte.geom.cga.DelaunayTriangulation;
import org.geolatte.geom.jts.JTS;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.triangulate.DelaunayTriangulationBuilder;
import org.openjdk.jmh.annotations.*;

import java.util.concurrent.TimeUnit;

/**
 * Delaunay triangulation of random points and of points on a grid.
 *
 * <p>JTS also builds its triangles as polygons, so its time includes a little more work than ours.</p>
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(value = 3, jvmArgsAppend = "-Xmx4g")
public class DelaunayBenchmark {

    public enum Input {RANDOM, GRID}

    @Param({"1000", "10000", "100000"})
    public int n;

    @Param
    public Input input;

    private Geometry<C2D> points;
    private org.locationtech.jts.geom.Geometry jtsPoints;
    private final GeometryFactory factory = new GeometryFactory();

    @Setup
    public void setup() {
        points = input == Input.GRID ? Shapes.gridPoints(n) : Shapes.randomPoints(n, 3);
        jtsPoints = JTS.to(points);
        // JTS is not exact: it can miss a few triangles at the border
        Checks.sameValue("Number of triangles", geolatte().getNumTriangles(), jts().getNumGeometries(), 1e-2);
    }

    @Benchmark
    public DelaunayTriangulation<C2D> geolatte() {
        return DelaunayTriangulation.of(points);
    }

    @Benchmark
    public org.locationtech.jts.geom.Geometry jts() {
        DelaunayTriangulationBuilder builder = new DelaunayTriangulationBuilder();
        builder.setSites(jtsPoints);
        return builder.getTriangles(factory);
    }
}
