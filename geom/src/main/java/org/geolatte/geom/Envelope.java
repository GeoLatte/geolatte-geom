package org.geolatte.geom;

import org.geolatte.geom.crs.CoordinateReferenceSystem;

import static java.lang.String.format;

/**
 * Closed, axis-aligned bounds on X and Y (longitude and latitude in a geographic CRS).
 * Containment and intersection use only these two axes. A point or line can have a non-empty
 * envelope, and contact at an edge or corner counts as intersection.
 *
 * <p>Bounds are expressed in the horizontal axis units of the CRS. Construction normalizes
 * geographic longitudes and orders the two endpoints on each axis. A NaN horizontal bound
 * produces an empty envelope. Non-empty bounds must be finite.</p>
 *
 * <p>Corner accessors return positions in the full CRS with zero on any Z or M axis.
 * An empty envelope returns empty corners. Binary envelope operations require equal CRSs,
 * including for empty operands. An empty envelope is within every envelope in its CRS.</p>
 *
 * @see Geometry#getEnvelope()
 * @see Box
 * @author Karel Maesen, Geovise BVBA, 2011
 */
public class Envelope<P extends Position> {

    private final CoordinateReferenceSystem<P> crs;
    private final double minX, minY, maxX, maxY;


    /**
     * Creates an empty envelope in the given CRS.
     */
    public Envelope(CoordinateReferenceSystem<P> crs) {
        this(Double.NaN, Double.NaN, Double.NaN, Double.NaN, crs);
    }

    /**
     * Creates an envelope from the horizontal ordinates of two corners, in either order.
     * A non-empty result requires matching horizontal units. Z and M are ignored.
     */
    public Envelope(P lowerLeft, P upperRight, CoordinateReferenceSystem<P> crs) {
        this(lowerLeft.getCoordinate(0), lowerLeft.getCoordinate(1), upperRight.getCoordinate(0), upperRight.getCoordinate(1), crs);
        if (!isEmpty()) {
            var units = CoordinateDomain.of(crs);
            units.requireSameHorizontalUnits(lowerLeft.domain);
            units.requireSameHorizontalUnits(upperRight.domain);
        }
    }


    /**
     * Creates an envelope from two horizontal coordinate pairs in the units of the CRS.
     *
     * @param minC1 minimum first coordinate
     * @param minC2 minimum second coordinate
     * @param maxC1 maximum first coordinate
     * @param maxC2 maximum second coordinate
     * @param crs   the <code>CoordinateReferenceSystem</code> for the coordinates
     *              of the envelope.
     */
    public Envelope(double minC1, double minC2, double maxC1, double maxC2, CoordinateReferenceSystem<P> crs) {
        if (crs == null) {
            throw new IllegalArgumentException("Null CRS argument not allowed");
        }

        this.crs = crs;
        var domain = CoordinateDomain.of(crs.getPositionFactory());
        if (Double.isNaN(minC1) || Double.isNaN(minC2) || Double.isNaN(maxC1) || Double.isNaN(maxC2)) {
            minX = minY = maxX = maxY = Double.NaN;
            return;
        }
        minC1 = domain.normalizeX(minC1, minC2);
        maxC1 = domain.normalizeX(maxC1, maxC2);
        minX = Math.min(minC1, maxC1);
        minY = Math.min(minC2, maxC2);
        maxX = Math.max(minC1, maxC1);
        maxY = Math.max(minC2, maxC2);
    }

    /**
     * Returns the <code>CoordinateReferenceSystem</code> for this <code>Envelope</code>
     *
     * @return the coordinate reference system
     */
    public CoordinateReferenceSystem<P> getCoordinateReferenceSystem() {
        return this.crs;
    }


    /**
     * Returns the lower-left point of this <code>Envelope</code>.
     *
     * @return the lower-left point
     */
    public P lowerLeft() {
        return corner(minX, minY);
    }

    /**
     * Returns the upper-right point of this <code>Envelope</code>.
     *
     * @return the upper-right point
     */
    public P upperRight() {
        return corner(maxX, maxY);
    }

    /**
     * Returns the upper-left point of this <code>Envelope</code>.
     *
     * @return the upper-left point
     */
    public P upperLeft() {
        return corner(minX, maxY);
    }

    /**
     * Returns the lower-right point of this <code>Envelope</code>.
     *
     * @return the lower-right point
     */
    public P lowerRight() {
        return corner(maxX, minY);
    }

    private P corner(double x, double y) {
        if (isEmpty()) return Positions.mkPosition(crs);
        double[] coordinates = new double[crs.getCoordinateDimension()];
        coordinates[0] = x;
        coordinates[1] = y;
        return Positions.mkPosition(crs, coordinates);
    }

    /**
     * Returns the lower left and upper right coordinates in 2D for this envelope.
     *
     * @return {@code [ll.x, ll.y, ur.x, ur.y]} for Cartesian envelopes; {@code [ll.lon, ll.lat, ur.lon, ur.lat]} for Geographic envelopes
     */
    public double[] toArray(){
        return new double[]{minX, minY, maxX, maxY};
    }

    public String toString() {
		return getCoordinateReferenceSystem().getCrsId().toString() + "LL: " +
				lowerLeft() +
				" - UR: " +
				upperRight();
    }

    protected double getMinC0() {
        return minX;
    }

    protected double getMinC1() {
        return minY;
    }

    protected double getMaxC0() {
        return maxX;
    }

    protected double getMaxC1() {
        return maxY;
    }

    /**
     * Returns the smallest envelope enclosing both operands. An empty operand contributes no bounds.
     * A null argument returns this envelope.
     *
     * @param other other Envelope
     * @return an <code>Envelope</code> that encompasses both operands.
     * @throws IllegalArgumentException when the operand <code>Envelope</code>s don't have the same coordinate reference system.
     */
    public Envelope<P> union(Envelope<P> other) {
        if (other == null) return this;
        checkSameCrs(other);
        if (other.isEmpty()) return this;
        if (isEmpty()) return other;
        double minC0 = Math.min(getMinC0(), other.getMinC0());
        double minC1 = Math.min(getMinC1(), other.getMinC1());
        double maxC0 = Math.max(getMaxC0(), other.getMaxC0());
        double maxC1 = Math.max(getMaxC1(), other.getMaxC1());
        return new Envelope<>(minC0, minC1, maxC0, maxC1, this.getCoordinateReferenceSystem());
    }

    /**
     * Intersects the specified <code>Envelope</code> with this <code>Envelope</code> and returns the result.
     *
     * @param other the Envelope to intersect with this instance
     * @return the set-theoretic intersection of this Envelope and the specified Envelope.
     * @throws IllegalArgumentException when the specified <code>Envelope</code> doesn't have the same coordinate reference system as this instance.
     */
    public Envelope<P> intersect(Envelope<P> other) {
        checkSameCrs(other);
        if (this.isEmpty() || other.isEmpty()) return mkEmpty();
        double minC0 = Math.max(getMinC0(), other.getMinC0());
        double minC1 = Math.max(getMinC1(), other.getMinC1());
        double maxC0 = Math.min(getMaxC0(), other.getMaxC0());
        double maxC1 = Math.min(getMaxC1(), other.getMaxC1());
        if (minC0 > maxC0 || minC1 > maxC1)
            return mkEmpty();
        return new Envelope<>(minC0, minC1, maxC0, maxC1, this.getCoordinateReferenceSystem());

    }

    private void checkSameCrs(Envelope<?> other) {
        if (!crs.equals(other.crs)) throw new IllegalArgumentException("Envelopes have different CRS.");
    }

    private Envelope<P> mkEmpty() {
        return new Envelope<>(crs);
    }

    /**
     * Checks whether this <code>Envelope</code> is empty.
     *
     * @return true iff this instance  is empty (the empty set).
     */
    public boolean isEmpty() {
        return Double.isNaN(minX);
    }

    /**
     * Checks whether this <code>Envelope</code> is contained within the specified <code>Envelope</code>
     *
     * @param other the other <code>Envelope</code>
     * @return true iff this instance is contained within the specified <code>Envelope</code>
     * @throws IllegalArgumentException when the specified <code>Envelope</code> doesn't have the same coordinate reference system as this instance.
     */
    public boolean within(Envelope<P> other) {
        checkSameCrs(other);
        if (isEmpty()) return true;
        if (other.isEmpty()) return false;
        return other.getMinC0() <= this.getMinC0() &&
                other.getMaxC0() >= this.getMaxC0() &&
                other.getMinC1() <= this.getMinC1() &&
                other.getMaxC1() >= this.getMaxC1();
    }

    /**
     * Checks whether this <code>Envelope</code> contains the specifies <code>Envelope</code>.
     *
     * @param other the other <code>Envelope</code>
     * @return true iff this instance contains the specified <code>Envelope</code>
     * @throws IllegalArgumentException when the specified <code>Envelope</code> doesn't have the same coordinate reference system as this instance.
     */
    public boolean contains(Envelope<P> other) {
        return other.within(this);
    }

    /**
     * Checks whether this <code>Envelope</code> contains the specifies <code>Envelope</code>.
     *
     * @param p the <code>Point</code>
     * @return true iff this instance contains the specified <code>Point</code>
     * @throws IllegalArgumentException if the position class or non-empty horizontal units differ.
     */
    public boolean contains(P p) {
        if (!p.getClass().equals(this.getCoordinateReferenceSystem().getPositionClass()))
            throw new IllegalArgumentException("Position and envelope of different types");
        if (isEmpty() || p.isEmpty()) return false;
        CoordinateDomain.of(crs).requireSameHorizontalUnits(p.domain);
        return getMinC0() <= p.getCoordinate(0) &&
                getMaxC0() >= p.getCoordinate(0) &&
                getMinC1() <= p.getCoordinate(1) &&
                getMaxC1() >= p.getCoordinate(1);
    }

    /**
     * Checks whether this <code>Envelope</code> intersects the specifies <code>Envelope</code>.
     *
     * <p>Two instances intersect when their set-theoretic intersection is non-empty.</p>
     *
     * @param other the other <code>Envelope</code>
     * @return true iff this instance intersects with the other <code>Envelope</code>
     * @throws IllegalArgumentException when the specified <code>Envelope</code> doesn't have the same coordinate reference system as this instance.
     */
    public boolean intersects(Envelope<P> other) {
        checkSameCrs(other);
        return !(isEmpty() || other.isEmpty()) &&
                !(this.getMaxC0() < other.getMinC0() ||
                        this.getMinC0() > other.getMaxC0() ||
                        this.getMaxC1() < other.getMinC1() ||
                        this.getMinC1() > other.getMaxC1());
    }


    @SuppressWarnings("unchecked")
    public <Q extends Position> Envelope<Q> as(Class<Q> castToType){
        if (! castToType.isAssignableFrom(this.crs.getPositionClass()) ) {
            throw new ClassCastException(format("Can't cast a %s to a %s", this.crs.getPositionClass().getName(),
                    castToType.getName()));
        }
        return (Envelope<Q>)this;
    }


    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;

        Envelope<?> envelope = (Envelope<?>) o;

        return crs.equals(envelope.crs)
                && Double.compare(minX, envelope.minX) == 0 && Double.compare(minY, envelope.minY) == 0
                && Double.compare(maxX, envelope.maxX) == 0 && Double.compare(maxY, envelope.maxY) == 0;
    }

    @Override
    public int hashCode() {
        int result = crs.hashCode();
        if (isEmpty()) return result;
        result = 31 * result + Double.hashCode(minX);
        result = 31 * result + Double.hashCode(minY);
        result = 31 * result + Double.hashCode(maxX);
        return 31 * result + Double.hashCode(maxY);
    }

}
