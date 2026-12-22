package org.geolatte.geom;

import java.util.Objects;

import org.geolatte.geom.crs.CoordinateReferenceSystem;

import static java.lang.String.format;

/**
 * A 2D envelope or bounding box implementation.
 *
 * <p>An <code>Envelope</code> determines a 2D area characterized by a lower-left and an upper-right coordinate.</p>
 * <p>An <code>Envelope</code> is empty if the set of enclosed points are empty, and has empty corner positions. Reading their coordinates yields NaN.</p>
 *
 * @author Karel Maesen, Geovise BVBA, 2011
 */
public class Envelope<P extends Position> {

    private final CoordinateReferenceSystem<P> crs;
    private final P lowerLeft;
    private final P upperRight;


    /**
     * Creates an empty Envelop
     */
    public Envelope(CoordinateReferenceSystem<P> crs) {
        this.crs = crs;
        lowerLeft = Positions.mkPosition(crs);
        upperRight = lowerLeft;
    }
    /**
     * Creates an instance from specified lower-left and upper-right <code>Point</code>s.
     * If the positions have coordinate dimension higher than 2, the Z/M coordinate values will be
     * set to 0 in the constructed Envelope
     *
     * @param lowerLeft  the <code>Point</code> designating the lower-left coordinates
     * @param upperRight the <code>Point</code> designating the upper-right coordinates
     *                   of the envelope.
     */
    public Envelope(P lowerLeft, P upperRight, CoordinateReferenceSystem<P> crs) {
        this(lowerLeft.getCoordinate(0), lowerLeft.getCoordinate(1), upperRight.getCoordinate(0), upperRight.getCoordinate(1), crs);
        if (!isEmpty()) {
            var units = HorizontalCoordinateDomain.of(crs);
            units.requireSameUnits(lowerLeft.horizontal);
            units.requireSameUnits(upperRight.horizontal);
        }
    }


    /**
     * Create an instance using the specified coordinates and <code>CoordinateReferenceSystem</code>.
     * If the {@code CoordinateReferenceSystem} has coordinate dimension higher than 2, the Z/M coordinate values will be set to 0
     * in the envelope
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
        if (Double.isNaN(minC1) || Double.isNaN(minC2) || Double.isNaN(maxC1) || Double.isNaN(maxC2)) {
            this.lowerLeft = Positions.mkPosition(crs);
            this.upperRight = this.lowerLeft;
            return;
        }
        var horizontal = HorizontalCoordinateDomain.of(crs);
        minC1 = horizontal.normalizeX(minC1, minC2);
        maxC1 = horizontal.normalizeX(maxC1, maxC2);
        this.lowerLeft = corner(Math.min(minC1, maxC1), Math.min(minC2, maxC2));
        this.upperRight = corner(Math.max(minC1, maxC1), Math.max(minC2, maxC2));
    }

    /**
     * Returns the <code>CoordinateReferenceSystem</code> for this <code>Envelope</code>
     *
     * @return the coordinate referenced system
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
        return this.lowerLeft;
    }

    /**
     * Returns the upper-right point of this <code>Envelope</code>.
     *
     * @return the upper-right point
     */
    public P upperRight() {
        return this.upperRight;
    }

    /**
     * Returns the upper-left point of this <code>Envelope</code>.
     *
     * @return the upper-left point
     */
    public P upperLeft() {
        return isEmpty() ? lowerLeft : corner(lowerLeft.getCoordinate(0), upperRight.getCoordinate(1));
    }

    /**
     * Returns the lower-right point of this <code>Envelope</code>.
     *
     * @return the lower-right point
     */
    public P lowerRight() {
        return isEmpty() ? upperRight : corner(upperRight.getCoordinate(0), lowerLeft.getCoordinate(1));
    }

    private P corner(double x, double y) {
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
        return new double[]{lowerLeft.getCoordinate(0), lowerLeft.getCoordinate(1), upperRight.getCoordinate(0), upperRight.getCoordinate(1)};
    }

    public String toString() {
		return getCoordinateReferenceSystem().getCrsId().toString() + "LL: " +
				this.lowerLeft.toString() +
				" - UR: " +
				this.upperRight.toString();
    }

    protected double getMinC0() {
        return lowerLeft.getCoordinate(0);
    }

    protected double getMinC1() {
        return lowerLeft.getCoordinate(1);
    }

    protected double getMaxC0() {
        return upperRight.getCoordinate(0);
    }

    protected double getMaxC1() {
        return upperRight.getCoordinate(1);
    }

    /**
     * Creates an <code>Envelope</code> that is the set-theoretic union of this {@code Envelope} with the specified {@code Envelope}
     *
     * @param other other Envelope
     * @return an <code>Envelope</code> that encompasses both operands.
     * @throws IllegalArgumentException when the operand <code>Envelope</code>s don't have the same coordinate reference system.
     */
    public Envelope<P> union(Envelope<P> other) {
        if (other == null || other.isEmpty()) return this;
        if (!this.getCoordinateReferenceSystem().equals(other.getCoordinateReferenceSystem()))
            throw new IllegalArgumentException("Envelopes have different CRS.");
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
        if (this.isEmpty() || other.isEmpty()) return mkEmpty();
        if (!this.getCoordinateReferenceSystem().equals(other.getCoordinateReferenceSystem()))
            throw new IllegalArgumentException("Envelopes have different CRS.");
        double minC0 = Math.max(getMinC0(), other.getMinC0());
        double minC1 = Math.max(getMinC1(), other.getMinC1());
        double maxC0 = Math.min(getMaxC0(), other.getMaxC0());
        double maxC1 = Math.min(getMaxC1(), other.getMaxC1());
        if (minC0 > maxC0 || minC1 > maxC1)
            return mkEmpty();
        return new Envelope<>(minC0, minC1, maxC0, maxC1, this.getCoordinateReferenceSystem());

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
        return lowerLeft.isEmpty();
    }

    /**
     * Checks whether this <code>Envelope</code> is contained within the specified <code>Envelope</code>
     *
     * @param other the other <code>Envelope</code>
     * @return true iff this instance is contained within the specified <code>Envelope</code>
     * @throws IllegalArgumentException when the specified <code>Envelope</code> doesn't have the same coordinate reference system as this instance.
     */
    public boolean within(Envelope<P> other) {
        if (isEmpty()) return true;
        if (other.isEmpty()) return false;
        if (!this.getCoordinateReferenceSystem().equals(other.getCoordinateReferenceSystem()))
            throw new IllegalArgumentException("Envelopes have different CRS.");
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
        lowerLeft.horizontal.requireSameUnits(p.horizontal);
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

        if (!Objects.equals(crs, envelope.crs)) return false;
        if (this.isEmpty() && envelope.isEmpty()) return true;
        return Objects.equals(lowerLeft, envelope.lowerLeft) && Objects.equals(upperRight, envelope.upperRight);
    }

    @Override
    public int hashCode() {
        int result = crs != null ? crs.hashCode() : 0;
        if (isEmpty()) return result;
        result = 31 * result + (lowerLeft != null ? lowerLeft.hashCode() : 0);
        result = 31 * result + (upperRight != null ? upperRight.hashCode() : 0);
        return result;
    }

}
