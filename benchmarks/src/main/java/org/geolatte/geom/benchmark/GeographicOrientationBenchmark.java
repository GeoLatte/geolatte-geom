package org.geolatte.geom.benchmark;

import org.geolatte.geom.cga.geographic.NVector;
import org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates;
import org.openjdk.jmh.annotations.*;

import java.util.Random;
import java.util.concurrent.TimeUnit;

/**
 * On which side of an edge on the ellipsoid a position lies: the predicate under all operations on longitude and
 * latitude. The time is that of 1,024 calls.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(value = 3)
public class GeographicOrientationBenchmark {

    private static final int COUNT = 1024;

    /**
     * Where the three positions of a call lie
     */
    public enum Positions {
        /** anywhere: the sign is clear */
        RANDOM,
        /** within a nanometre of each other's edges: the sign is not clear from the doubles */
        NEAR,
        /** on one meridian, at whole degrees */
        MERIDIAN,
        /** on the equator, at whole degrees */
        EQUATOR
    }

    @Param
    public Positions positions;

    private NVector[] vs;

    @Setup
    public void setup() {
        Random random = new Random(7);
        vs = new NVector[3 * COUNT];
        for (int i = 0; i < COUNT; i++) {
            double lon = 360 * random.nextDouble() - 180, lat = 160 * random.nextDouble() - 80;
            for (int j = 0; j < 3; j++) {
                switch (positions) {
                    case RANDOM:
                        vs[3 * i + j] = NVector.of(360 * random.nextDouble() - 180, 180 * random.nextDouble() - 90);
                        break;
                    case NEAR:
                        // nearly along a meridian, with steps of about 1e-14 degrees across it
                        vs[3 * i + j] = NVector.of(lon + j * Math.ulp(lon), lat + j * 0.01 * random.nextDouble());
                        break;
                    case MERIDIAN:
                        vs[3 * i + j] = NVector.of(Math.rint(lon), Math.rint(lat) + j);
                        break;
                    default:
                        vs[3 * i + j] = NVector.of(Math.rint(lon) + j, 0);
                }
            }
        }
    }

    @Benchmark
    public int geolatte() {
        int sum = 0;
        for (int i = 0; i < vs.length; i += 3) sum += EllipsoidPredicates.orientation(vs[i], vs[i + 1], vs[i + 2]);
        return sum;
    }
}
