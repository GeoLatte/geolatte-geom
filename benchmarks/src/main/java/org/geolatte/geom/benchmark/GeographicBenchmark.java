package org.geolatte.geom.benchmark;

import org.geolatte.geom.G2D;
import org.geolatte.geom.Geometry;
import org.geolatte.geom.GeographicGeometryOperations;
import org.openjdk.jmh.annotations.*;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The operations on longitude and latitude: relate, overlay and buffer. There is nothing to compare with: JTS has no
 * such operations. Use it to compare two versions of the library.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(value = 3, jvmArgsAppend = "-Xmx4g")
public class GeographicBenchmark {

    private static final GeographicGeometryOperations OPS = GeographicGeometryOperations.Default;

    @Param({"1000", "10000"})
    public int n;

    @Param
    public GeographicShapes.Pair shape;

    private Geometry<G2D> a, b;

    @Setup
    public void setup() {
        List<Geometry<G2D>> pair = shape.create(n);
        a = pair.get(0);
        b = pair.get(1);
        if (!OPS.isValid(a) || !OPS.isValid(b)) throw new IllegalStateException("A shape is not valid");
    }

    @Benchmark
    public Object geolatteMatrix() {
        return OPS.relate(a, b);
    }

    @Benchmark
    public boolean geolatteIntersects() {
        return OPS.intersects(a, b);
    }

    @Benchmark
    public Object geolatteIntersection() {
        return OPS.intersection(a, b);
    }

    @Benchmark
    public Object geolatteUnion() {
        return OPS.union(a, b);
    }

    @Benchmark
    public Object geolatteBuffer() {
        return OPS.buffer(a, 1000);
    }
}
