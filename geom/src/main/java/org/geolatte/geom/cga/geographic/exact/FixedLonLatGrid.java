/*
 * This file is part of the GeoLatte project.
 *
 *     GeoLatte is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU Lesser General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     GeoLatte is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU Lesser General Public License for more details.
 *
 *     You should have received a copy of the GNU Lesser General Public License
 *     along with GeoLatte.  If not, see <http://www.gnu.org/licenses/>.
 *
 * Copyright (C) 2010 - 2026 and Ownership of code is shared by:
 * Geovise bvba - Generaal Eisenhowerlei 9 - 2140 Antwerpen (http://www.geovise.com)
 */
package org.geolatte.geom.cga.geographic.exact;

import org.geolatte.geom.cga.exact.GridCell;
import org.geolatte.geom.cga.geographic.NVector;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * A fixed grid of longitudes and latitudes with a decimal cell size g in degrees, such as 10<sup>&minus;7</sup>, and
 * the radii of the snap rounding on it. The design and the proofs are in {@code docs/geographic-fixed-grid.md}
 * (&sect;2 and &sect;3); {@link LonLatGrid} is the counterpart for the double grid.
 *
 * <ul>
 *   <li><b>Cell sizes:</b> 10<sup>&minus;10</sup> &le; g &le; 1, and 90 / g is an integer, so that the poles and
 *   &plusmn;180 are grid values (decision D3).</li>
 *   <li><b>Nodes</b> are the positions (k g, j g) with &minus;180 &lt; k g &le; 180 and |j g| &le; 90, represented
 *   by the doubles nearest to k g and j g. The nodes at a pole are one position, and have longitude 0 (decision
 *   D5).</li>
 *   <li><b>Rounding:</b> a latitude &phi; rounds to j g with j = &lfloor;&phi; / g + &frac12;&rfloor;, and a
 *   longitude, after reduction to [&minus;180, 180], to k g likewise, with &minus;180 replaced by 180. Halves
 *   round up. The rounding is exact ({@link GridCell#round}).</li>
 * </ul>
 *
 * <p>{@link #snap(NVector)} rounds a position to its node: a vector that carries a longitude and latitude (an input
 * vertex) by rounding them, any other vector (a constructed position) by rounding toLatLon of it. By Theorem 1 of the
 * note, the node lies within the covering radius</p>
 * <pre>
 *   r_G = 2 asin(&frac12; &radic;(A&sup2; + B&sup2;)) + 2 e_V,  A = B = (g/2 + 8.5&middot;2<sup>&minus;45</sup>)&middot;&pi;/180
 * </pre>
 * <p>of the position, with e_V the error of toVector. snap checks the distance exactly, so the guarantee does not
 * depend on the accuracy of the elementary functions; the theorem only shows that the check cannot fail. No search
 * window is needed.</p>
 *
 * <p><b>Radii.</b> As on the double grid, the radii of the snap rounding are defined by their thresholds, squared
 * sines that are doubles, rounded in the safe direction. They derive from r&#772;_G = &radic;(A&sup2; +
 * B&sup2;)(1 + 10<sup>&minus;4</sup>) + 2 e_V &ge; r_G, computed in {@code BigDecimal} with an upper bound on
 * &pi;:</p>
 * <ul>
 *   <li>{@link #sin2Covering()} &ge; r&#772;_G&sup2;: the radius r_C that snap checks; r_C &ge; r_G;</li>
 *   <li>{@link #sin2Rho()} &ge; ((1 + 10<sup>&minus;3</sup>) r&#772;_G)&sup2;: the snap radius &rho;. Then &rho;
 *   &minus; r_C exceeds 10<sup>&minus;3</sup> r&#772;_G &minus; 2<sup>&minus;52</sup> r&#772;_G &gt;
 *   1.2&middot;10<sup>&minus;15</sup>, more than the errors of the constructed crossing and bisector points, so
 *   their nodes lie within &rho; of the exact points;</li>
 *   <li>{@link #sin2Deviation()} &ge; &kappa;&sup2; sin&sup2;&rho; &ge; sin&sup2;(&kappa;&rho;) with &kappa; = 1.1:
 *   the bound on the deviation of a rounded arc;</li>
 *   <li>{@link #sin2Separation()}: the distance from a new anchor to the existing sites exceeds the angle whose
 *   squared sine this is (Lemma 6 of {@code docs/geographic-snap-rounding.md}); it is at most &rho; &minus; r_C
 *   &minus; {@link EllipsoidConstructions#BISECTOR_ERROR}.</li>
 * </ul>
 * <p>No transcendental function is evaluated. {@link #coveringRadius()}, {@link #rho()} and {@link #deviation()} are
 * upper bounds on the angles, for floating point filters.</p>
 *
 * <p>Instances are immutable.</p>
 */
public final class FixedLonLatGrid {

    /**
     * The smallest cell size, in degrees: 10<sup>&minus;10</sup> (about 11 &micro;m)
     */
    public static final BigDecimal MIN_CELL_SIZE = new BigDecimal("1e-10");

    /**
     * The largest cell size, in degrees: 1 (about 111 km)
     */
    public static final BigDecimal MAX_CELL_SIZE = BigDecimal.ONE;

    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    private static final BigDecimal NINETY = BigDecimal.valueOf(90);
    private static final MathContext UP = new MathContext(40, RoundingMode.UP);
    private static final MathContext DOWN = new MathContext(40, RoundingMode.DOWN);
    // a relative bound on the rounding of a BigDecimal operation with 40 digits
    private static final BigDecimal ULP40 = new BigDecimal("1e-39");
    // upper bounds on pi and the square root of 2
    private static final BigDecimal PI_UP = new BigDecimal("3.141592653589793238462643383279502884198");
    private static final BigDecimal SQRT2_UP = new BigDecimal("1.414213562373095048801688724209698078570");
    // e_V, the angle between toVector and the exact direction (docs/geographic-snap-bound.md, section 4.2)
    private static final BigDecimal TO_VECTOR_ERROR = new BigDecimal("4.9166e-16");
    // the error of toLatLon in a coordinate, at most 8 doubles of at most 2^-45 degrees each, plus the distance
    // from the grid value to the double that represents it (docs/geographic-fixed-grid.md, Theorem 1)
    private static final BigDecimal CONVERSION_ERROR = new BigDecimal(8.5 * 0x1p-45);
    // 2 asin(y / 2) <= y (1 + 10^-4) for y <= 0.0124, the largest value for a cell size of 1 degree
    private static final BigDecimal ASIN_FACTOR = new BigDecimal("1.0001");
    private static final BigDecimal RHO_FACTOR = new BigDecimal("1.001");
    private static final BigDecimal KAPPA_SQUARED = new BigDecimal("1.21");

    private final BigDecimal size;
    private final GridCell cell;
    private final double coveringRadius;
    private final double sin2Covering;
    private final double sin2Rho;
    private final double rho;
    private final double sin2Deviation;
    private final double deviation;
    private final double sin2Separation;

    private FixedLonLatGrid(BigDecimal size) {
        this.size = size;
        this.cell = GridCell.of(size);
        // the covering radius: r_G <= sqrt(2) A (1 + 10^-4) + 2 e_V
        BigDecimal a = size.divide(TWO).add(CONVERSION_ERROR).multiply(PI_UP).divide(BigDecimal.valueOf(180), UP);
        BigDecimal rBar = a.multiply(SQRT2_UP).multiply(ASIN_FACTOR).add(TO_VECTOR_ERROR.multiply(TWO)).round(UP);
        this.coveringRadius = up(rBar);
        this.sin2Covering = up(rBar.pow(2));
        this.sin2Rho = up(rBar.multiply(RHO_FACTOR).pow(2));
        this.rho = asinSqrtUp(sin2Rho);
        // sin(kappa rho) <= kappa sin(rho), as sin(kappa t) - kappa sin(t) decreases for kappa >= 1
        this.sin2Deviation = up(new BigDecimal(sin2Rho).multiply(KAPPA_SQUARED));
        this.deviation = asinSqrtUp(sin2Deviation);
        // rho - r_C = asin(sqrt(sin2Rho)) - asin(sqrt(sin2Covering)) >= sqrt(sin2Rho) - sqrt(sin2Covering), since the
        // derivative of asin is at least 1
        BigDecimal separation = sqrtDown(sin2Rho).subtract(sqrtUp(sin2Covering))
                .subtract(new BigDecimal(EllipsoidConstructions.BISECTOR_ERROR));
        if (separation.signum() <= 0) {
            throw new IllegalStateException("No separation of anchors for the cell size " + size.toPlainString());
        }
        // asin(x) <= x (1 + x^2 / 4) <= x / (1 - 10^-6) for x <= 0.002
        this.sin2Separation = down(separation.multiply(new BigDecimal("0.999999")).pow(2));
    }

    /**
     * @param size the cell size in degrees
     * @return the grid with this cell size
     * @throws IllegalArgumentException if the size is not in [10<sup>&minus;10</sup>, 1], or does not divide 90
     */
    public static FixedLonLatGrid of(BigDecimal size) {
        Objects.requireNonNull(size);
        if (size.compareTo(MIN_CELL_SIZE) < 0 || size.compareTo(MAX_CELL_SIZE) > 0) {
            throw new IllegalArgumentException("The cell size of a geographic grid must lie between 1e-10 and 1"
                    + " degree: " + size.toPlainString());
        }
        if (NINETY.remainder(size).signum() != 0) {
            throw new IllegalArgumentException("The cell size of a geographic grid must divide 90 degrees: "
                    + size.toPlainString());
        }
        return new FixedLonLatGrid(size.stripTrailingZeros());
    }

    /**
     * @return the cell size in degrees
     */
    public BigDecimal cellSize() {
        return size;
    }

    /**
     * Returns the node that a longitude and latitude round to.
     *
     * @param lon the longitude in degrees
     * @param lat the latitude in degrees, in [&minus;90, 90]
     * @return the vector of the node; it carries the node's longitude and latitude
     * @throws IllegalArgumentException if the longitude is not finite, or the latitude is not in [&minus;90, 90]
     */
    public NVector node(double lon, double lat) {
        checkLonLat(lon, lat);
        double la = cell.round(lat);
        return NVector.of(roundLon(lon, la), la);
    }

    /**
     * Returns the node that p rounds to: that of the longitude and latitude p carries, or else that of toLatLon(p).
     * A node is returned unchanged.
     *
     * @return the vector of the node, within r_G of p; it carries the node's longitude and latitude
     * @throws IllegalStateException if the node is farther than the radius of {@link #sin2Covering()} from p, which
     *                               Theorem 1 excludes
     */
    public NVector snap(NVector p) {
        double lon, lat;
        if (p.hasLonLat()) {
            lon = p.getLon();
            lat = p.getLat();
        } else {
            lon = NVector.toLongitude(p.getX(), p.getY());
            lat = NVector.toLatitude(p.getX(), p.getY(), p.getZ());
        }
        double la = cell.round(lat), lo = roundLon(lon, la);
        if (p.hasLonLat() && same(lo, lon) && same(la, lat)) return p;
        NVector q = NVector.of(lo, la);
        if (EllipsoidPredicates.compareDistance(p, q, sin2Covering) > 0) {
            throw new IllegalStateException("No node within the covering radius of " + p + " on " + this);
        }
        return q;
    }

    /**
     * @return true if p carries the longitude and latitude of a node, as the doubles that represent it: it is then
     * its own node. The position (&minus;180, &phi;), for instance, is not a node, but rounds to the node (180,
     * &phi;), which is the same position.
     */
    public boolean isNode(NVector p) {
        if (!p.hasLonLat()) return false;
        double lon = p.getLon(), lat = p.getLat(), la = cell.round(lat);
        return same(la, lat) && same(roundLon(lon, la), lon);
    }

    // the longitude of the node of (lon, lat), given its latitude la
    private double roundLon(double lon, double la) {
        if (Math.abs(la) == 90) return 0;
        // the remainder is exact, and lies in [-180, 180]
        double l = cell.round(Math.IEEEremainder(lon, 360));
        return l == -180 ? 180 : l;
    }

    // the same double; 0 and -0 differ, so that nodes are represented in one way
    private static boolean same(double a, double b) {
        return Double.compare(a, b) == 0;
    }

    private static void checkLonLat(double lon, double lat) {
        if (!Double.isFinite(lon) || !(Math.abs(lat) <= 90)) {
            throw new IllegalArgumentException("Invalid longitude or latitude: (" + lon + ", " + lat + ")");
        }
    }

    // ---------------------------------------------------------------------------------------------------------
    // radii
    // ---------------------------------------------------------------------------------------------------------

    /**
     * @return r&#772;_G, an upper bound on the covering radius r_G in radians, rounded up
     */
    public double coveringRadius() {
        return coveringRadius;
    }

    /**
     * @return the squared sine of the radius that {@link #snap(NVector)} checks: at least r&#772;_G&sup2;
     */
    public double sin2Covering() {
        return sin2Covering;
    }

    /**
     * @return the squared sine of the snap radius &rho;: at least ((1 + 10<sup>&minus;3</sup>) r&#772;_G)&sup2;
     */
    public double sin2Rho() {
        return sin2Rho;
    }

    /**
     * @return an upper bound on the snap radius &rho; in radians
     */
    public double rho() {
        return rho;
    }

    /**
     * @return the squared sine of the deviation bound &kappa;&rho;: at least sin&sup2;(&kappa;&rho;), with &kappa; =
     * 1.1
     */
    public double sin2Deviation() {
        return sin2Deviation;
    }

    /**
     * @return an upper bound on the deviation bound in radians, the angle whose squared sine is
     * {@link #sin2Deviation()}
     */
    public double deviation() {
        return deviation;
    }

    /**
     * @return the squared sine of the separation of a new anchor from the existing sites: its angle is at most &rho;
     * &minus; r_C &minus; {@link EllipsoidConstructions#BISECTOR_ERROR}, with r_C the radius of
     * {@link #sin2Covering()}
     */
    public double sin2Separation() {
        return sin2Separation;
    }

    // the double nearest above v
    private static double up(BigDecimal v) {
        double d = v.doubleValue();
        return new BigDecimal(d).compareTo(v) < 0 ? Math.nextUp(d) : d;
    }

    // the double nearest below v
    private static double down(BigDecimal v) {
        double d = v.doubleValue();
        return new BigDecimal(d).compareTo(v) > 0 ? Math.nextDown(d) : d;
    }

    private static BigDecimal sqrtUp(double s) {
        return new BigDecimal(s).sqrt(UP).multiply(BigDecimal.ONE.add(ULP40));
    }

    private static BigDecimal sqrtDown(double s) {
        return new BigDecimal(s).sqrt(DOWN).multiply(BigDecimal.ONE.subtract(ULP40));
    }

    // an upper bound on asin(sqrt(s)) for s <= 0.01: asin(x) <= x (1 + x^2 / 5) <= x (1 + s / 4)
    private static double asinSqrtUp(double s) {
        return up(sqrtUp(s).multiply(BigDecimal.ONE.add(new BigDecimal(s).divide(BigDecimal.valueOf(4)))));
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof FixedLonLatGrid && ((FixedLonLatGrid) o).size.compareTo(size) == 0;
    }

    @Override
    public int hashCode() {
        return size.hashCode();
    }

    @Override
    public String toString() {
        return "FixedLonLatGrid[" + size.toPlainString() + "]";
    }
}
