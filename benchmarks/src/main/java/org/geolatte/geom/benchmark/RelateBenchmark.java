package org.geolatte.geom.benchmark;

import org.geolatte.geom.C2D;
import org.geolatte.geom.Geometry;
import org.geolatte.geom.cga.Relate;
import org.geolatte.geom.jts.JTS;
import org.locationtech.jts.operation.relateng.RelateNG;
import org.locationtech.jts.operation.relateng.RelatePredicate;
import org.openjdk.jmh.annotations.*;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * How two shapes relate: the full DE-9IM matrix, and the yes/no question whether they intersect
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(value = 3, jvmArgsAppend = "-Xmx4g")
public class RelateBenchmark {

    @Param({"1000", "10000", "100000"})
    public int n;

    @Param
    public Shapes.Pair shape;

    private Geometry<C2D> a, b;
    private org.locationtech.jts.geom.Geometry jtsA, jtsB;

    @Setup
    public void setup() {
        List<Geometry<C2D>> pair = shape.create(n);
        a = pair.get(0);
        b = pair.get(1);
        jtsA = JTS.to(a);
        jtsB = JTS.to(b);
        Checks.same("Matrix", geolatteMatrix().toString(), jtsMatrix().toString());
        Checks.same("Intersects", geolatteIntersects(), jtsIntersects());
    }

    @Benchmark
    public Object geolatteMatrix() {
        return Relate.relate(a, b);
    }

    @Benchmark
    public Object jtsMatrix() {
        return RelateNG.relate(jtsA, jtsB);
    }

    @Benchmark
    public boolean geolatteIntersects() {
        return Relate.intersects(a, b);
    }

    @Benchmark
    public boolean jtsIntersects() {
        return RelateNG.relate(jtsA, jtsB, RelatePredicate.intersects());
    }
}
