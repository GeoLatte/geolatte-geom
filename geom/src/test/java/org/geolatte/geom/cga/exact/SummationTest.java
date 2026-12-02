package org.geolatte.geom.cga.exact;

import org.junit.Test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Random;

import static org.junit.Assert.*;

public class SummationTest {

    @Test
    public void emptySumIsZero() {
        Summation sum = new Summation();
        assertEquals(0, sum.signum());
        assertEquals(0.0, sum.round(), 0);
        assertThrows(ArithmeticException.class, () -> Summation.roundQuotient(new Summation().add(1), sum));
        assertEquals(0.0, Summation.roundQuotient(sum, new Summation().add(3)), 0);
    }

    @Test
    public void cancellation() {
        Summation sum = new Summation().add(1e300).add(1).add(-1e300);
        assertEquals(1.0, sum.round(), 0);
        assertEquals(1, sum.signum());
        // 1 + 2^-53 is a tie: rounded to even
        assertEquals(1.0, new Summation().add(1).add(0x1p-53).round(), 0);
        assertEquals(1 + 0x1p-52, new Summation().add(1).add(0x1p-53).add(0x1p-200).round(), 0);
        assertEquals(1 + 0x1p-51, new Summation().add(1).add(0x1p-52).add(0x1p-53).round(), 0);
        // a product that is not representable: (1 + 2^-30)^2 - 1 - 2^-29 = 2^-60
        double a = 1 + 0x1p-30;
        assertEquals(0x1p-60, new Summation().addProduct(a, a).add(-1).add(-0x1p-29).round(), 0);
    }

    @Test
    public void scaleAndQuotients() {
        Summation sum = new Summation().add(3);
        assertEquals(1.5, sum.round(-1), 0);
        assertEquals(Double.MIN_VALUE, new Summation().add(1).round(-1074), 0);
        assertEquals(0.0, new Summation().add(1).round(-1076), 0);            // below half the smallest subnormal
        assertEquals(Double.POSITIVE_INFINITY, new Summation().add(1).round(1100), 0);
        assertEquals(1.0 / 3, Summation.roundQuotient(new Summation().add(1), new Summation().add(3)), 0);
        assertEquals(-2.0 / 3, Summation.roundQuotient(new Summation().add(2), new Summation().add(-3)), 0);
    }

    @Test
    public void rejectsNonFiniteValues() {
        assertThrows(IllegalArgumentException.class, () -> new Summation().add(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new Summation().addProduct(1, Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> new Summation().addProduct(1, 2, Double.NaN));
    }

    @Test
    public void randomSumsMatchBigDecimal() {
        Random random = new Random(3);
        for (int k = 0; k < 3000; k++) {
            Summation sum = new Summation();
            Summation other = new Summation();
            BigDecimal exact = BigDecimal.ZERO, exactOther = BigDecimal.ZERO;
            int terms = 1 + random.nextInt(40);
            for (int t = 0; t < terms; t++) {
                double a = randomDouble(random), b = randomDouble(random), c = randomDouble(random);
                switch (random.nextInt(4)) {
                    case 0:
                        sum.add(a);
                        exact = exact.add(new BigDecimal(a));
                        break;
                    case 1:
                        sum.addProduct(a, b);
                        exact = exact.add(new BigDecimal(a).multiply(new BigDecimal(b)));
                        break;
                    case 2:
                        sum.addProduct(a, b, c);
                        exact = exact.add(new BigDecimal(a).multiply(new BigDecimal(b)).multiply(new BigDecimal(c)));
                        break;
                    default:
                        other.addProduct(a, b);
                        exactOther = exactOther.add(new BigDecimal(a).multiply(new BigDecimal(b)));
                }
            }
            if (random.nextBoolean()) {
                // cancel (most of) the sum
                double r = exact.doubleValue();
                if (Double.isFinite(r)) {
                    sum.add(-r);
                    exact = exact.subtract(new BigDecimal(r));
                }
            }
            assertEquals(exact.signum(), sum.signum());
            assertEquals(roundExactly(exact, BigDecimal.ONE), sum.round(), 0);
            if (exactOther.signum() != 0) {
                assertEquals(roundExactly(exact, exactOther), Summation.roundQuotient(sum, other), 0);
                Summation combined = new Summation().add(1, sum).add(-1, other);
                assertEquals(roundExactly(exact.subtract(exactOther), BigDecimal.ONE), combined.round(), 0);
            }
        }
    }

    @Test
    public void productsOfFourFactorsAndOfSums() {
        Random random = new Random(11);
        for (int k = 0; k < 2000; k++) {
            Summation x = new Summation(), y = new Summation();
            BigDecimal ex = BigDecimal.ZERO, ey = BigDecimal.ZERO;
            for (int t = 0; t < 1 + random.nextInt(6); t++) {
                double a = smallDouble(random), b = smallDouble(random), c = smallDouble(random),
                        d = smallDouble(random);
                x.addProduct(a, b, c, d);
                ex = ex.add(big(a).multiply(big(b)).multiply(big(c)).multiply(big(d)));
                y.addProduct(c, d);
                ey = ey.add(big(c).multiply(big(d)));
            }
            double f = smallDouble(random);
            BigDecimal expected = ex.multiply(ey).subtract(ex.multiply(big(f)));
            Summation product = new Summation().addProduct(x, y).add(-1, new Summation().addProduct(f, x));
            assertEquals(expected.signum(), product.signum());
            assertEquals(roundExactly(expected, BigDecimal.ONE), product.round(), 0);
            // a sum multiplied by itself, and added to itself
            Summation square = new Summation().add(1, x);
            square.addProduct(square, square);
            assertEquals(roundExactly(ex.multiply(ex).add(ex), BigDecimal.ONE), square.round(), 0);
            if (ex.signum() != 0) {
                assertEquals(exponent(ex), x.getExponent());
            }
        }
    }

    @Test
    public void exponents() {
        assertEquals(0, new Summation().add(1).getExponent());
        assertEquals(-1, new Summation().add(1).add(-0x1p-60).getExponent());
        assertEquals(-1074, new Summation().add(Double.MIN_VALUE).getExponent());
        // below the range of doubles: a product of four tiny factors goes to the BigInteger part
        assertEquals(-2400, new Summation().addProduct(0x1p-600, 0x1p-600, 0x1p-600, 0x1p-600).getExponent());
        assertEquals(2000, new Summation().addProduct(0x1p500, 0x1p500, 0x1p500, 0x1p500).getExponent());
        assertThrows(ArithmeticException.class, () -> new Summation().add(1).add(-1).getExponent());
    }

    // the exponent e with 2^e <= |v| < 2^(e+1)
    private static int exponent(BigDecimal v) {
        BigDecimal abs = v.abs();
        // an estimate from the number of decimal digits, then corrected with exact powers of two
        int e = (int) Math.floor((abs.precision() - abs.scale() - 1) * 3.321928094887362);
        while (pow2(e).compareTo(abs) > 0) e--;
        while (pow2(e + 1).compareTo(abs) <= 0) e++;
        return e;
    }

    private static BigDecimal pow2(int e) {
        return e >= 0 ? BigDecimal.valueOf(2).pow(e) : BigDecimal.ONE.divide(BigDecimal.valueOf(2).pow(-e));
    }

    private static BigDecimal big(double v) {
        return new BigDecimal(v);
    }

    // a double with a random sign and significand, and an exponent that lets products of four underflow at times
    private static double smallDouble(Random random) {
        double v = (1 + random.nextDouble()) * Math.scalb(1.0, random.nextInt(520) - 400);
        if (random.nextInt(10) == 0) v = Math.rint(v);
        return random.nextBoolean() ? v : -v;
    }

    // a double with a random sign, significand and exponent; products of three of them stay finite
    private static double randomDouble(Random random) {
        double v = (1 + random.nextDouble()) * Math.scalb(1.0, random.nextInt(600) - 300);
        if (random.nextInt(8) == 0) v = Math.scalb(v, random.nextBoolean() ? 700 : -700);
        if (random.nextInt(10) == 0) v = Math.rint(v);   // also zero, and integers
        return random.nextBoolean() ? v : -v;
    }

    // num / den, rounded to the nearest double (ties to even), independently of the implementation under test
    public static double roundExactly(BigDecimal num, BigDecimal den) {
        if (num.signum() == 0) return 0;
        double c = num.divide(den, MathContext.DECIMAL128).doubleValue();
        if (Double.isInfinite(c)) return c;
        if (c == 0) c = num.signum() * den.signum() > 0 ? Double.MIN_VALUE : -Double.MIN_VALUE;
        for (int iteration = 0; iteration < 10; iteration++) {
            double down = Math.nextDown(c), up = Math.nextUp(c);
            int lo = compare(num, den, midpoint(c, down));
            int hi = compare(num, den, midpoint(c, up));
            if (lo < 0) {
                c = down;
            } else if (hi > 0) {
                c = up;
            } else if (lo == 0) {
                return even(c) ? c : down;
            } else if (hi == 0) {
                return even(c) ? c : up;
            } else {
                return c;
            }
        }
        throw new AssertionError("no convergence");
    }

    private static BigDecimal midpoint(double a, double b) {
        return new BigDecimal(a).add(new BigDecimal(b)).divide(BigDecimal.valueOf(2));
    }

    private static int compare(BigDecimal num, BigDecimal den, BigDecimal m) {
        return num.subtract(m.multiply(den)).signum() * den.signum();
    }

    private static boolean even(double v) {
        return (Double.doubleToRawLongBits(v) & 1) == 0;
    }
}
