package org.geolatte.geom.benchmark;

import org.geolatte.geom.C2D;
import org.geolatte.geom.Geometry;
import org.geolatte.geom.cga.Area;
import org.geolatte.geom.cga.Buffer;
import org.geolatte.geom.jts.JTS;
import org.locationtech.jts.operation.buffer.BufferOp;
import org.openjdk.jmh.annotations.*;

import java.util.concurrent.TimeUnit;

/**
 * Buffers with the default style. The cases cover one big ring (smooth or noisy) and many small rings (points).
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(value = 3, jvmArgsAppend = "-Xmx4g")
public class BufferBenchmark {

    public enum Input {
        SMOOTH_OUTWARD(50), SMOOTH_INWARD(-20), NOISY_OUTWARD(50), POINTS(5);

        final double distance;

        Input(double distance) {
            this.distance = distance;
        }

        Geometry<C2D> create(int n) {
            switch (this) {
                case POINTS:
                    return Shapes.randomPoints(n, 3);
                case NOISY_OUTWARD:
                    return Shapes.wavy(n, 0.5, 500000, 200000, 42);
                default:
                    return Shapes.wavy(n, 0, 500000, 200000, 42);
            }
        }
    }

    @Param({"1000", "10000"})
    public int n;

    @Param
    public Input input;

    private Geometry<C2D> geometry;
    private org.locationtech.jts.geom.Geometry jtsGeometry;

    @Setup
    public void setup() {
        geometry = input.create(n);
        jtsGeometry = JTS.to(geometry);
        // both libraries approximate arcs and simplify the input, each in its own way
        Checks.sameValue("Area", Area.of(geolatte()), jts().getArea(), 1e-2);
    }

    @Benchmark
    public Geometry<C2D> geolatte() {
        return Buffer.buffer(geometry, input.distance);
    }

    @Benchmark
    public org.locationtech.jts.geom.Geometry jts() {
        return BufferOp.bufferOp(jtsGeometry, input.distance);
    }
}
