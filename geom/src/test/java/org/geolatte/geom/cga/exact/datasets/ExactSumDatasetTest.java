package org.geolatte.geom.cga.exact.datasets;

import org.geolatte.geom.cga.exact.Essa;
import org.geolatte.geom.cga.exact.ExactSum;
import org.geolatte.geom.cga.exact.Interval;
import org.geolatte.geom.cga.exact.Summation;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.Rational;
import org.geolatte.geom.cga.exact.datasets.CgaDatasets.SumCase;
import org.junit.Test;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.Assert.*;

/**
 * Tests the number types {@link Summation}, {@link ExactSum}, {@link Essa} and {@link Interval} against the
 * externally generated dataset {@code cga/datasets/v1/exact_sum.jsonl} (see {@link CgaDatasets} and the README next
 * to the file).
 *
 * <p>Each case is a sum of terms, each the product of 1 to 4 doubles, with its exact value as a reduced fraction,
 * its sign, its exponent (2<sup>e</sup> &le; |value| &lt; 2<sup>e+1</sup>) and the value correctly rounded to a
 * double. The sums are integer polynomials whose value is derived by hand, with severe cancellation. Every factor is
 * scaled by 2<sup>k</sup>, which scales the value of a sum of d-factor products by 2<sup>dk</sup>. Each sum appears
 * as given, with its terms reversed, negated (the first factor of every term), and both. That gives 137 cases: 62
 * positive, 62 negative and 13 zero.</p>
 * <table>
 *     <caption>Case families</caption>
 *     <tr><th>Family</th><th>Scales k</th><th>Sum</th><th>What it exercises</th></tr>
 *     <tr><td>cancel, cancel-many</td><td>-1074 to 900</td><td>2<sup>60</sup> + 1 - 2<sup>60</sup>, and 100 times
 *     2<sup>52</sup> + 1 - 2<sup>52</sup></td><td>cancellation of single terms, from subnormal values to terms
 *     beyond the range of the partial sums of {@link Summation}</td></tr>
 *     <tr><td>product-difference, triple, quadruple</td><td>-600 to 500</td><td>(2<sup>27</sup> + 1)(2<sup>27</sup>
 *     - 1) - 2<sup>54</sup> = -1, and the expansions of (2<sup>18</sup> + 1)<sup>3</sup> and
 *     (2<sup>13</sup> + 1)<sup>4</sup> minus all but the last term</td><td>error-free products; underflowing products
 *     (values down to 2<sup>-1200</sup>, which round to a signed zero) and overflowing ones (2<sup>1054</sup>)</td></tr>
 *     <tr><td>tie-down, tie-up</td><td>-1074, 0, 900</td><td>2<sup>53</sup> + 1 and 2<sup>53</sup> + 3</td><td>exact
 *     midpoints between two doubles, rounded to even</td></tr>
 *     <tr><td>near-tie-above, near-tie-below</td><td>-1074, 0, 900</td><td>2<sup>61</sup> + 2<sup>8</sup> &plusmn;
 *     1</td><td>a unit beyond the midpoint decides the rounding</td></tr>
 *     <tr><td>zero</td><td>-600, 0, 500</td><td>3&middot;5 - 5&middot;3 + 7 - 7</td><td>an exact zero: positive
 *     zero</td></tr>
 *     <tr><td>overflow, overflow-tie, largest</td><td>970, 971</td><td>2<sup>1024</sup>, 2<sup>1024</sup> -
 *     2<sup>970</sup> and the largest double</td><td>rounding to infinity, also from the midpoint between the largest
 *     double (odd) and 2<sup>1024</sup></td></tr>
 *     <tr><td>empty</td><td>0</td><td>no terms</td><td>zero</td></tr>
 * </table>
 */
public class ExactSumDatasetTest {

    private static final List<SumCase> CASES = CgaDatasets.sumCases();

    /**
     * The fixture is complete: 137 distinct cases, 62 positive, 62 negative and 13 zero. The value, sign, exponent
     * and rounding agree with an independent exact evaluation. This guards against a corrupted copy of the resource.
     */
    @Test
    public void fixtureIsComplete() {
        assertEquals(137, CASES.size());
        Set<String> ids = new HashSet<>();
        for (SumCase c : CASES) assertTrue("Duplicate id " + c.id(), ids.add(c.id()));
        check(c -> {
            Rational value = Rational.ZERO;
            for (double[] factors : c.terms()) {
                Rational term = Rational.of(1);
                for (double f : factors) term = term.multiply(Rational.of(f));
                value = value.add(term);
            }
            if (!value.equals(c.value())) return "the terms add up to " + value;
            if (value.signum() != c.sign()) return "wrong sign";
            if (c.sign() != 0 && exponent(value) != c.exponent()) return "wrong exponent " + c.exponent();
            return CgaDatasets.roundingError(c.rounded(), c.value());
        });
        Map<Integer, Long> signs = CASES.stream()
                .collect(Collectors.groupingBy(SumCase::sign, TreeMap::new, Collectors.counting()));
        assertEquals(Map.of(-1, 62L, 0, 13L, 1, 62L), signs);
    }

    /**
     * {@link Summation} is exact: its sign and exponent are those of the exact value, {@link Summation#round()} is
     * the correctly rounded value (with the sign of a zero that a negative value rounds to), and
     * {@link Summation#round(int)} rounds the value times 2<sup>&plusmn;60</sup> correctly. The value is the same
     * when the second half of the terms is added as a separate sum, and when the sum is multiplied by a sum of 1.
     */
    @Test
    public void summationIsExact() {
        check(c -> {
            Summation sum = summation(c, 0, c.terms().length);
            if (sum.signum() != c.sign()) return "signum " + sum.signum();
            if (c.sign() != 0 && sum.getExponent() != c.exponent()) return "getExponent " + sum.getExponent();
            if (!same(sum.round(), c.rounded())) return "round " + sum.round() + ", expected " + c.rounded();
            for (int scale : new int[]{-60, 60}) {
                Rational scaled = c.value().multiply(power(scale));
                String error = CgaDatasets.roundingError(sum.round(scale), scaled);
                if (error != null) return "round(" + scale + ") " + sum.round(scale) + " " + error;
            }
            int half = c.terms().length / 2;
            Summation split = summation(c, 0, half).add(1, summation(c, half, c.terms().length));
            if (!same(split.round(), c.rounded()) || split.signum() != c.sign()) return "add(1, other) differs";
            Summation difference = summation(c, 0, half).add(-1, negated(c, half));
            if (!same(difference.round(), c.rounded())) return "add(-1, other) differs";
            Summation product = new Summation().addProduct(sum, new Summation().add(1));
            return same(product.round(), c.rounded()) ? null : "addProduct(sum, 1) differs";
        });
    }

    /**
     * {@link Summation#getExponent()} throws for a zero sum.
     */
    @Test
    public void summationOfZeroHasNoExponent() {
        for (SumCase c : CASES) {
            if (c.sign() != 0) continue;
            try {
                summation(c, 0, c.terms().length).getExponent();
                fail(c.id() + ": getExponent of zero should throw");
            } catch (ArithmeticException expected) {
                // expected
            }
        }
    }

    /**
     * {@link ExactSum} represents the value exactly, unless {@link ExactSum#isExact()} reports that a product
     * underflowed or overflowed: the exact sum of its terms is then the value, and {@link ExactSum#signum()} (by
     * ESSA) is its sign. Otherwise {@code signum()} throws. The sums whose products stay between 2<sup>-968</sup> and
     * 2<sup>1020</sup> are exact.
     */
    @Test
    public void exactSumIsExactOrSaysSo() {
        int[] exact = {0};
        check(c -> {
            ExactSum sum = new ExactSum();
            for (double[] f : c.terms()) {
                switch (f.length) {
                    case 1 -> sum.add(f[0]);
                    case 2 -> sum.addProduct(f[0], f[1]);
                    case 3 -> sum.addProduct(f[0], f[1], f[2]);
                    default -> sum.addProduct(f[0], f[1], f[2], f[3]);
                }
            }
            if (!sum.isExact()) {
                try {
                    sum.signum();
                    return "signum of an inexact sum should throw";
                } catch (ArithmeticException expected) {
                    return null;
                }
            }
            exact[0]++;
            Rational total = Rational.ZERO;
            for (double t : sum.terms()) total = total.add(Rational.of(t));
            if (!total.equals(c.value())) return "the terms add up to " + total;
            return sum.signum() == c.sign() ? null : "signum " + sum.signum();
        });
        // all but the 32 sums with a product below 2^-968 (product-difference at 2^-600, triple, quadruple and zero at
        // their smallest scale) or a term of at least 2^1020 (product-difference at 2^500, the overflow families)
        assertTrue("Only " + exact[0] + " sums are exact", exact[0] >= 105);
    }

    /**
     * {@link Essa#sign} gives the exact sign of the sums of single terms below {@link Essa#MAX_SUMMAND}, and
     * rejects the others.
     */
    @Test
    public void essaSign() {
        check(c -> {
            double[] terms = new double[c.terms().length];
            boolean valid = true;
            for (int i = 0; i < terms.length; i++) {
                if (c.terms()[i].length != 1) return null;
                terms[i] = c.terms()[i][0];
                valid &= Math.abs(terms[i]) < Essa.MAX_SUMMAND;
            }
            try {
                int sign = Essa.sign(terms);
                if (!valid) return "should reject summands of at least MAX_SUMMAND";
                return sign == c.sign() ? null : "sign " + sign;
            } catch (IllegalArgumentException e) {
                return valid ? "rejects valid summands: " + e.getMessage() : null;
            }
        });
    }

    /**
     * Evaluated in {@link Interval} arithmetic, every sum is enclosed, and its {@link Interval#signum()} is the
     * exact sign or {@link Interval#UNDECIDED}. The sum of two doubles is the narrowest enclosure, with
     * {@link Interval#add} and with {@link Interval#difference}.
     */
    @Test
    public void intervalEnclosesTheSum() {
        check(c -> {
            Interval sum = Interval.ZERO;
            for (double[] factors : c.terms()) {
                Interval term = factors.length == 1 ? Interval.of(factors[0])
                        : Interval.product(factors[0], factors[1]);
                for (int i = 2; i < factors.length; i++) term = term.mul(Interval.of(factors[i]));
                sum = sum.add(term);
            }
            if (!encloses(sum, c.value())) return "the enclosure " + sum + " misses the value";
            int sign = sum.signum();
            if (sign != Interval.UNDECIDED && sign != c.sign()) return "signum " + sign;
            double[][] t = c.terms();
            if (t.length == 2 && t[0].length == 1 && t[1].length == 1) {
                double[] narrowest = narrowest(c);
                Interval added = Interval.of(t[0][0]).add(Interval.of(t[1][0]));
                Interval difference = Interval.difference(t[0][0], -t[1][0]);
                for (Interval i : new Interval[]{added, difference}) {
                    if (i.lo() != narrowest[0] || i.hi() != narrowest[1]) {
                        return i + " is not the narrowest enclosure [" + narrowest[0] + ", " + narrowest[1] + "]";
                    }
                }
            }
            return null;
        });
    }

    // ---------------------------------------------------------------------------------------------------------

    private static Summation summation(SumCase c, int from, int to) {
        Summation sum = new Summation();
        for (int i = from; i < to; i++) {
            double[] f = c.terms()[i];
            switch (f.length) {
                case 1 -> sum.add(f[0]);
                case 2 -> sum.addProduct(f[0], f[1]);
                case 3 -> sum.addProduct(f[0], f[1], f[2]);
                default -> sum.addProduct(f[0], f[1], f[2], f[3]);
            }
        }
        return sum;
    }

    // the terms from index 'from' on, negated (by the first factor)
    private static Summation negated(SumCase c, int from) {
        Summation sum = new Summation();
        for (int i = from; i < c.terms().length; i++) {
            double[] f = c.terms()[i].clone();
            f[0] = -f[0];
            switch (f.length) {
                case 1 -> sum.add(f[0]);
                case 2 -> sum.addProduct(f[0], f[1]);
                case 3 -> sum.addProduct(f[0], f[1], f[2]);
                default -> sum.addProduct(f[0], f[1], f[2], f[3]);
            }
        }
        return sum;
    }

    // the narrowest machine interval around the exact value: [r, r] if it is a double, else the doubles around it
    private static double[] narrowest(SumCase c) {
        double r = c.rounded();
        if (Double.isInfinite(r)) return r > 0 ? new double[]{Double.MAX_VALUE, r} : new double[]{r, -Double.MAX_VALUE};
        int side = c.value().compareTo(Rational.of(r));
        if (side == 0) return new double[]{r, r};
        return side > 0 ? new double[]{r, Math.nextUp(r)} : new double[]{Math.nextDown(r), r};
    }

    private static boolean encloses(Interval i, Rational v) {
        if (Double.isNaN(i.lo()) || Double.isNaN(i.hi())) return false;
        boolean aboveLo = i.lo() == Double.NEGATIVE_INFINITY || (i.lo() != Double.POSITIVE_INFINITY
                && Rational.of(i.lo()).compareTo(v) <= 0);
        boolean belowHi = i.hi() == Double.POSITIVE_INFINITY || (i.hi() != Double.NEGATIVE_INFINITY
                && v.compareTo(Rational.of(i.hi())) <= 0);
        return aboveLo && belowHi;
    }

    private static int exponent(Rational v) {
        Rational a = v.abs();
        int e = a.num().bitLength() - a.den().bitLength();
        while (power(e).compareTo(a) > 0) e--;
        while (power(e + 1).compareTo(a) <= 0) e++;
        return e;
    }

    private static Rational power(int e) {
        return e >= 0 ? new Rational(BigInteger.ONE.shiftLeft(e), BigInteger.ONE)
                : new Rational(BigInteger.ONE, BigInteger.ONE.shiftLeft(-e));
    }

    // equal including the sign of zero
    private static boolean same(double a, double b) {
        return Double.doubleToRawLongBits(a) == Double.doubleToRawLongBits(b);
    }

    private static void check(Function<SumCase, String> test) {
        List<String> failures = new ArrayList<>();
        for (SumCase c : CASES) {
            try {
                String error = test.apply(c);
                if (error != null) failures.add(c.id() + ": " + error);
            } catch (RuntimeException e) {
                failures.add(c.id() + ": " + e);
            }
        }
        assertTrue(failures.size() + " failures:\n" + String.join("\n", failures), failures.isEmpty());
    }
}
