package org.geolatte.geom.benchmark;

import org.geolatte.geom.ByteBuffer;
import org.geolatte.geom.ByteOrder;
import org.geolatte.geom.C2D;
import org.geolatte.geom.Geometry;
import org.geolatte.geom.codec.Wkb;
import org.geolatte.geom.jts.JTS;
import org.locationtech.jts.io.ByteOrderValues;
import org.locationtech.jts.io.ParseException;
import org.locationtech.jts.io.WKBReader;
import org.locationtech.jts.io.WKBWriter;
import org.openjdk.jmh.annotations.*;

import java.util.Arrays;
import java.util.concurrent.TimeUnit;

/**
 * Reading and writing WKB, without a coordinate reference system code
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(value = 3, jvmArgsAppend = "-Xmx4g")
public class WkbBenchmark {

    @Param({"10", "1000", "100000"})
    public int n;

    private Geometry<C2D> geometry;
    private org.locationtech.jts.geom.Geometry jtsGeometry;
    private byte[] wkb;

    @Setup
    public void setup() throws ParseException {
        // JTS geometries from JTS itself, so that both libraries use their own storage
        geometry = Shapes.wavy(n, 0.5, 500000, 200000, 42);
        wkb = new WKBWriter(2, ByteOrderValues.LITTLE_ENDIAN).write(JTS.to(geometry));
        jtsGeometry = new WKBReader().read(wkb);
        Checks.same("Geometry", JTS.to(geolatteRead()).equalsExact(jtsGeometry), true);
        Checks.same("Geometry", new WKBReader().read(geolatteWrite().toByteArray()).equalsExact(jtsGeometry), true);
        Checks.same("Bytes", Arrays.equals(jtsWrite(), wkb), true);
    }

    @Benchmark
    public Geometry<?> geolatteRead() {
        return Wkb.fromWkb(ByteBuffer.from(wkb));
    }

    @Benchmark
    public org.locationtech.jts.geom.Geometry jtsRead() throws ParseException {
        return new WKBReader().read(wkb);
    }

    @Benchmark
    public ByteBuffer geolatteWrite() {
        return Wkb.toWkb(geometry, ByteOrder.NDR);
    }

    @Benchmark
    public byte[] jtsWrite() {
        return new WKBWriter(2, ByteOrderValues.LITTLE_ENDIAN).write(jtsGeometry);
    }
}
