package org.geolatte.geom.benchmark;

import org.geolatte.geom.C2D;
import org.geolatte.geom.Geometry;
import org.geolatte.geom.cga.Area;
import org.geolatte.geom.cga.Grid;
import org.geolatte.geom.cga.Overlay;
import org.geolatte.geom.jts.JTS;
import org.locationtech.jts.geom.PrecisionModel;
import org.locationtech.jts.operation.overlayng.OverlayNG;
import org.locationtech.jts.operation.overlayng.OverlayNGRobust;
import org.openjdk.jmh.annotations.*;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Intersection and union of two shapes, and the intersection rounded to millimetres
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(value = 3, jvmArgsAppend = "-Xmx4g")
public class OverlayBenchmark {

    @Param({"1000", "10000", "100000"})
    public int n;

    @Param
    public Shapes.Pair shape;

    private Geometry<C2D> a, b;
    private org.locationtech.jts.geom.Geometry jtsA, jtsB;
    private final Grid grid = Grid.fixed("0.001");
    private final PrecisionModel precisionModel = JTS.toPrecisionModel(grid);

    @Setup
    public void setup() {
        List<Geometry<C2D>> pair = shape.create(n);
        a = pair.get(0);
        b = pair.get(1);
        jtsA = JtsShapes.of(a);
        jtsB = JtsShapes.of(b);
        Checks.sameValue("Area of the intersection", Area.of(geolatteIntersection()), jtsIntersection().getArea(), 1e-9);
        Checks.sameValue("Area of the union", Area.of(geolatteUnion()), jtsUnion().getArea(), 1e-9);
        // the libraries round to the grid in slightly different ways
        Checks.sameValue("Area on the grid", Area.of(geolatteIntersectionOnGrid()), jtsIntersectionOnGrid().getArea(), 1e-3);
    }

    @Benchmark
    public Geometry<C2D> geolatteIntersection() {
        return Overlay.intersection(a, b);
    }

    @Benchmark
    public org.locationtech.jts.geom.Geometry jtsIntersection() {
        return OverlayNGRobust.overlay(jtsA, jtsB, OverlayNG.INTERSECTION);
    }

    @Benchmark
    public Geometry<C2D> geolatteUnion() {
        return Overlay.union(a, b);
    }

    @Benchmark
    public org.locationtech.jts.geom.Geometry jtsUnion() {
        return OverlayNGRobust.overlay(jtsA, jtsB, OverlayNG.UNION);
    }

    @Benchmark
    public Geometry<C2D> geolatteIntersectionOnGrid() {
        return Overlay.intersection(a, b, grid);
    }

    @Benchmark
    public org.locationtech.jts.geom.Geometry jtsIntersectionOnGrid() {
        return OverlayNG.overlay(jtsA, jtsB, OverlayNG.INTERSECTION, precisionModel);
    }
}
