package org.geolatte.geom.cga.exact;

import org.locationtech.jts.algorithm.CGAlgorithmsDD;
import org.openjdk.jmh.annotations.*;

import java.util.Random;
import java.util.concurrent.TimeUnit;

/**
 * The orientation predicate: the time per call, over 1,024 different triangles.
 *
 * <p>It is in this package to reach the package-private first stage, which tells whether a triangle really needs the
 * slow stages.</p>
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(3)
public class OrientationBenchmark {

    static final int SIZE = 1024;

    /**
     * EASY: random triangles, which the first stage decides. HARD: nearly collinear points that the first stage cannot
     * decide, so they all need a slow stage.
     */
    public enum Kind {EASY, HARD}

    @Param
    public Kind kind;

    private double[] triangles;

    @Setup
    public void setup() {
        triangles = triangles(kind);
        int slow = 0;
        for (int k = 0; k < triangles.length; k += 6) {
            double[] t = triangles;
            int s = Predicates.orientation(t[k], t[k + 1], t[k + 2], t[k + 3], t[k + 4], t[k + 5]);
            int jts = CGAlgorithmsDD.orientationIndex(t[k], t[k + 1], t[k + 2], t[k + 3], t[k + 4], t[k + 5]);
            if (isSlow(t, k)) slow++;
            // JTS computes with about 32 digits, which is enough for these coordinates
            if (s != jts) throw new IllegalStateException("Orientation differs: GeoLatte " + s + ", JTS " + jts);
        }
        int expected = kind == Kind.HARD ? SIZE : 0;
        if (slow != expected) throw new IllegalStateException(slow + " slow triangles, expected " + expected);
    }

    static boolean isSlow(double[] t, int k) {
        return Predicates.orientationErrorBound(t[k], t[k + 1], t[k + 2], t[k + 3], t[k + 4], t[k + 5])
                == Interval.UNDECIDED;
    }

    public static double[] triangles(Kind kind) {
        Random random = new Random(1);
        double[] result = new double[6 * SIZE];
        double[] t = new double[6];
        for (int count = 0; count < SIZE; ) {
            if (kind == Kind.EASY) {
                for (int i = 0; i < 6; i += 2) {
                    t[i] = 500000 + 1000 * random.nextDouble();
                    t[i + 1] = 200000 + 1000 * random.nextDouble();
                }
            } else {
                // c is a point of segment ab, rounded to doubles: small coordinates keep that rounding so small that
                // the first stage can often not decide
                t[0] = random.nextDouble();
                t[1] = random.nextDouble();
                t[2] = t[0] + random.nextDouble();
                t[3] = t[1] + random.nextDouble();
                double f = random.nextDouble();
                t[4] = t[0] + f * (t[2] - t[0]);
                t[5] = t[1] + f * (t[3] - t[1]);
            }
            if (isSlow(t, 0) == (kind == Kind.HARD)) System.arraycopy(t, 0, result, 6 * count++, 6);
        }
        return result;
    }

    @Benchmark
    @OperationsPerInvocation(SIZE)
    public int geolatte() {
        double[] t = triangles;
        int sum = 0;
        for (int k = 0; k < t.length; k += 6) {
            sum += Predicates.orientation(t[k], t[k + 1], t[k + 2], t[k + 3], t[k + 4], t[k + 5]);
        }
        return sum;
    }

    @Benchmark
    @OperationsPerInvocation(SIZE)
    public int jts() {
        double[] t = triangles;
        int sum = 0;
        for (int k = 0; k < t.length; k += 6) {
            sum += CGAlgorithmsDD.orientationIndex(t[k], t[k + 1], t[k + 2], t[k + 3], t[k + 4], t[k + 5]);
        }
        return sum;
    }
}
