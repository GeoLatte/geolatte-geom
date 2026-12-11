package org.geolatte.geom.benchmark;

import org.geolatte.geom.C2D;
import org.geolatte.geom.Geometry;
import org.geolatte.geom.cga.Relate;
import org.geolatte.geom.cga.Validity;
import org.geolatte.geom.codec.Wkb;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ShapesTest {

    private static final int[] SIZES = {1000, 10000, 100000};

    @Test
    public void pairsAreValidAndOverlap() {
        for (Shapes.Pair shape : Shapes.Pair.values()) {
            for (int n : SIZES) {
                List<Geometry<C2D>> pair = shape.create(n);
                for (Geometry<C2D> g : pair) assertTrue(shape + " " + n, Validity.isValid(g));
                assertTrue(shape + " " + n, Relate.overlaps(pair.get(0), pair.get(1)));
            }
        }
    }

    @Test
    public void bufferInputsAreValid() {
        for (BufferBenchmark.Input input : BufferBenchmark.Input.values()) {
            for (int n : new int[]{1000, 10000}) assertTrue(input + " " + n, Validity.isValid(input.create(n)));
        }
    }

    /**
     * The shapes must never change: otherwise new timings cannot be compared with old ones. The test fails if the
     * coordinates of a shape differ in a single bit.
     */
    @Test
    public void shapesDoNotChange() {
        StringBuilder hashes = new StringBuilder();
        for (Shapes.Pair shape : Shapes.Pair.values()) hashes.append(shape).append(hash(shape.create(1000))).append('\n');
        for (BufferBenchmark.Input input : BufferBenchmark.Input.values()) {
            hashes.append(input).append(hash(List.of(input.create(1000)))).append('\n');
        }
        hashes.append("GRID").append(hash(List.of(Shapes.gridPoints(1000)))).append('\n');
        assertEquals(
                "SMOOTH 884716608 824291030\n" +
                "NOISY 477398084 207653295\n" +
                "SQUARES 283978011 1877392665\n" +
                "SMOOTH_OUTWARD 553093144\n" +
                "SMOOTH_INWARD 553093144\n" +
                "NOISY_OUTWARD 477398084\n" +
                "POINTS 161723544\n" +
                "GRID -1050340704\n",
                hashes.toString());
    }

    private static String hash(List<Geometry<C2D>> geometries) {
        StringBuilder result = new StringBuilder();
        for (Geometry<C2D> g : geometries) result.append(' ').append(Arrays.hashCode(Wkb.toWkb(g).toByteArray()));
        return result.toString();
    }
}
