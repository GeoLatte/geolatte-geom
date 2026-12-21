package org.geolatte.geom.cga.exact.datasets;

import org.geolatte.geom.cga.exact.GridCell;
import org.geolatte.geom.cga.exact.RoundingCell;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.Rational;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * An exact oracle for the cell datasets, independent of {@link RoundingCell}, {@link GridCell} and {@code Clip}: it
 * computes cells from their definitions in exact rational arithmetic, and clips segments against them.
 */
final class CellOracle {

    private static final Rational HALF = new Rational(BigInteger.ONE, BigInteger.TWO);
    private static final Rational TWO_TO_1024 = new Rational(BigInteger.TWO.pow(1024), BigInteger.ONE);

    private CellOracle() {
    }

    /**
     * One axis of a cell: from lo to hi, each end included or not.
     */
    record Side(Rational lo, Rational hi, boolean loClosed, boolean hiClosed) {
        boolean contains(Rational v) {
            int l = v.compareTo(lo), h = v.compareTo(hi);
            return (loClosed ? l >= 0 : l > 0) && (hiClosed ? h <= 0 : h < 0);
        }
    }

    /**
     * The rounding cell of the double v in one axis: between the midpoints with its neighbouring doubles (2^1024
     * beyond the largest), closed if v is even and open if it is odd.
     */
    static Side roundingSide(double v) {
        v = v + 0.0;
        double up = Math.nextUp(v), down = Math.nextDown(v);
        Rational x = Rational.of(v);
        Rational upper = Double.isInfinite(up) ? TWO_TO_1024 : Rational.of(up);
        Rational lower = Double.isInfinite(down) ? Rational.ZERO.subtract(TWO_TO_1024) : Rational.of(down);
        boolean even = (Double.doubleToRawLongBits(Math.abs(v)) & 1) == 0;
        return new Side(x.add(lower).multiply(HALF), x.add(upper).multiply(HALF), even, even);
    }

    /**
     * The grid cell with index i in one axis: [(i - 1/2) size, (i + 1/2) size).
     */
    static Side gridSide(BigInteger i, Rational size) {
        Rational centre = new Rational(i, BigInteger.ONE).multiply(size);
        Rational half = size.multiply(HALF);
        return new Side(centre.subtract(half), centre.add(half), true, false);
    }

    /**
     * The index of the grid cell containing v: floor(v / size + 1/2).
     */
    static BigInteger gridIndex(Rational v, Rational size) {
        return floor(v.divide(size).add(HALF));
    }

    static Rational of(BigDecimal d) {
        return d.scale() <= 0
                ? new Rational(d.toBigIntegerExact(), BigInteger.ONE)
                : new Rational(d.unscaledValue(), BigInteger.TEN.pow(d.scale()));
    }

    static BigInteger floor(Rational r) {
        BigInteger[] qr = r.num().divideAndRemainder(r.den());
        return qr[1].signum() < 0 ? qr[0].subtract(BigInteger.ONE) : qr[0];
    }

    /**
     * Clips the closed segment from a to b against the cells (an x and a y side each).
     *
     * @param met set to whether the segment meets each cell
     * @return the indices of the cells it meets, ordered by where it enters them; at an equal entry parameter the
     * cell that contains the entry point comes first
     */
    static List<Integer> metInOrder(double[] segment, Side[][] cells, boolean[] met) {
        Rational[] a = {Rational.of(segment[0]), Rational.of(segment[1])};
        Rational[] b = {Rational.of(segment[2]), Rational.of(segment[3])};
        record Entry(int cell, Rational t, boolean included) {
        }
        List<Entry> entries = new ArrayList<>();
        for (int i = 0; i < cells.length; i++) {
            Rational low = Rational.ZERO, high = Rational.of(1);
            boolean lowIn = true, highIn = true, empty = false;
            for (int axis = 0; axis < 2 && !empty; axis++) {
                Side side = cells[i][axis];
                Rational start = a[axis], d = b[axis].subtract(a[axis]);
                if (d.signum() == 0) {
                    empty = !side.contains(start);
                    continue;
                }
                Rational t0 = side.lo().subtract(start).divide(d), t1 = side.hi().subtract(start).divide(d);
                boolean c0 = side.loClosed(), c1 = side.hiClosed();
                if (d.signum() < 0) {
                    Rational t = t0;
                    t0 = t1;
                    t1 = t;
                    boolean c = c0;
                    c0 = c1;
                    c1 = c;
                }
                int c = t0.compareTo(low);
                if (c > 0) {
                    low = t0;
                    lowIn = c0;
                } else if (c == 0) {
                    lowIn &= c0;
                }
                c = t1.compareTo(high);
                if (c < 0) {
                    high = t1;
                    highIn = c1;
                } else if (c == 0) {
                    highIn &= c1;
                }
            }
            int c = low.compareTo(high);
            met[i] = !empty && !(c > 0 || (c == 0 && !(lowIn && highIn)));
            if (met[i]) entries.add(new Entry(i, low, lowIn));
        }
        entries.sort(Comparator.comparing(Entry::t).thenComparing(e -> !e.included()));
        List<Integer> order = new ArrayList<>();
        for (Entry e : entries) order.add(e.cell());
        return order;
    }
}
