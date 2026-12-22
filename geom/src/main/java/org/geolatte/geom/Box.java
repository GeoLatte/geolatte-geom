package org.geolatte.geom;

import java.util.Objects;

import org.geolatte.geom.crs.CoordinateReferenceSystem;

import static java.lang.String.format;

/**
 * A closed, axis-aligned box in all dimensions of its coordinate reference system (CRS),
 * including Z and M when present. Each interval includes both endpoints and may have zero width.
 * A non-empty box has finite, ordered bounds on every axis.
 * An empty box has two empty corner positions and contains no points.
 *
 * <p>Use {@link Geometry#getBoundingBox()} when every axis contributes to the extent.
 * For example, two point boxes at the same X/Y and different heights are disjoint.
 * {@link Geometry#getEnvelope()} gives their common horizontal extent.</p>
 *
 * <p>Containment and intersection compare corresponding intervals on every axis. Bounds use the
 * units of the CRS. Binary box operations require equal CRSs, including for empty operands.
 * A missing or infinite Z or M prevents construction of a non-empty box.</p>
 *
 * @see Envelope
 *
 * @author Karel Maesen, Geovise BVBA, 2011
 */
public class Box<P extends Position> {

    private final CoordinateReferenceSystem<P> crs;
    private final P lowerLeft;
    private final P upperRight;


    /** Creates the empty box in the given CRS. */
    public Box(CoordinateReferenceSystem<P> crs) {
        this.crs = crs;
        lowerLeft = Positions.mkPosition(crs);
        upperRight = lowerLeft;
    }

    /**
     * Creates a closed box from the bounds on each axis, or an empty box from two empty positions.
     * @throws IllegalArgumentException if the CRS is null, exactly one corner is empty, the corner dimensions differ
     * from the CRS, or any populated axis has a non-finite bound or a lower bound above its upper bound
     */
    public Box(P lowerLeft, P upperRight, CoordinateReferenceSystem<P> crs) {
        if (crs == null) {
            throw new IllegalArgumentException("Null CRS argument not allowed");
        }
        if (lowerLeft.getCoordinateDimension() != crs.getCoordinateDimension()
                || upperRight.getCoordinateDimension() != crs.getCoordinateDimension()) {
            throw new IllegalArgumentException("Box corners must match the CRS dimension");
        }
        if (lowerLeft.isEmpty() != upperRight.isEmpty()) {
            throw new IllegalArgumentException("Both box corners must be empty or both populated");
        }
        if (!lowerLeft.isEmpty()) {
            var units = CoordinateDomain.of(crs);
            units.requireSameUnits(lowerLeft.domain);
            units.requireSameUnits(upperRight.domain);
            for (int i = 0; i < crs.getCoordinateDimension(); i++) {
                double lower = lowerLeft.getCoordinate(i);
                double upper = upperRight.getCoordinate(i);
                if (!Double.isFinite(lower) || !Double.isFinite(upper) || lower > upper) {
                    throw new IllegalArgumentException("Box bounds must be finite and ordered on axis " + i);
                }
            }
        }
        this.crs = crs;
        this.lowerLeft = lowerLeft;
        this.upperRight = upperRight;
    }

    /**
     * Returns the <code>CoordinateReferenceSystem</code> for this <code>Box</code>
     *
     * @return the coordinate reference system
     */
    public CoordinateReferenceSystem<P> getCoordinateReferenceSystem() {
        return this.crs;
    }


    /**
     * Returns the lower-left point of this <code>Box</code>.
     *
     * @return the lower-left point
     */
    public P lowerLeft() {
        return this.lowerLeft;
    }

    /**
     * Returns the upper-right point of this <code>Box</code>.
     *
     * @return the upper-right point
     */
    public P upperRight() {
        return this.upperRight;
    }

    public String toString() {
		return getCoordinateReferenceSystem().getCrsId().toString() + "Box LL: " +
				this.lowerLeft.toString() +
				" - UR: " +
				this.upperRight.toString();
    }

    
    /**
     * Returns the smallest box enclosing both operands. An empty operand contributes no bounds.
     * A null argument returns this box.
     * @throws IllegalArgumentException if the boxes have different CRSs
     */
    public Box<P> union(Box<P> other) {
        if (other == null) return this;
        checkSameCrs(other);
        if (other.isEmpty()) return this;
        if (isEmpty()) return other;
        double[] lowerLeft = new double[getCoordinateDimension()];
        double[] upperRight = new double[getCoordinateDimension()];
        for (int i = 0; i < getCoordinateDimension(); i++){
            lowerLeft[i] = Math.min(this.lowerLeft.getCoordinate(i), other.lowerLeft.getCoordinate(i));
            upperRight[i] = Math.max(this.upperRight.getCoordinate(i), other.upperRight.getCoordinate(i));
        }
        return new Box<>(Positions.mkPosition(crs, lowerLeft), Positions.mkPosition(crs, upperRight) , crs);
    }

    /**
     * Returns the common closed bounds. The result is empty if either box is empty or their
     * intervals are disjoint on any axis. Touching boxes intersect along their shared boundary.
     * A null argument returns this box.
     * @throws IllegalArgumentException if the boxes have different CRSs
     */
    public Box<P> intersect(Box<P> other) {
        if (other == null) return this;
        checkSameCrs(other);
        if (isEmpty()) return this;
        if (other.isEmpty()) return other;
        double[] lowerLeft = new double[getCoordinateDimension()];
        double[] upperRight = new double[getCoordinateDimension()];
        for (int i = 0; i < getCoordinateDimension(); i++){
            if (isSeparatedOnAxis(other, i)) return mkEmpty(crs);

            lowerLeft[i] = Math.max(this.lowerLeft.getCoordinate(i), other.lowerLeft.getCoordinate(i));
            upperRight[i] = Math.min(this.upperRight.getCoordinate(i), other.upperRight.getCoordinate(i));
        }
        return new Box<>(Positions.mkPosition(crs, lowerLeft), Positions.mkPosition(crs, upperRight) , crs);

    }

    private void checkSameCrs(Box<P> other) {
        if (!crs.equals(other.crs)) throw new IllegalArgumentException("Boxes have different CRSs");
    }

    private boolean isSeparatedOnAxis(Box<P> other, int axis) {
        return lowerLeft.getCoordinate(axis) > other.upperRight.getCoordinate(axis)
                || upperRight.getCoordinate(axis) < other.lowerLeft.getCoordinate(axis);
    }

    /** Returns the empty box in the given CRS. */
    public static <P extends Position> Box<P> mkEmpty(CoordinateReferenceSystem<P> crs) {
        return new Box<>(crs);
    }

    public int getCoordinateDimension(){
        return crs.getCoordinateDimension();
    }
    
    /**
     * Checks whether this <code>Box</code> is empty.
     *
     * @return true iff this instance  is empty (the empty set).
     */
    public boolean isEmpty() {
        return lowerLeft.isEmpty();
    }

    /**
     * Returns true if every axis interval of this box is contained in the corresponding interval
     * of the other box, including its endpoints. An empty box is within every box in its CRS,
     * including another empty box. A null argument returns false.
     * @throws IllegalArgumentException if the boxes have different CRSs
     */
    public boolean within(Box<P> other) {
        if (other == null) return false;
        checkSameCrs(other);
        if (isEmpty()) return true;
        if (other.isEmpty()) return false;

        for (int i = 0; i < getCoordinateDimension(); i++){
            if (this.lowerLeft.getCoordinate(i) < other.lowerLeft.getCoordinate(i)  || this.upperRight.getCoordinate(i) >
                    other.upperRight.getCoordinate(i)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns the result of {@code other.within(this)}, including for empty boxes.
     * @throws IllegalArgumentException if the boxes have different CRSs
     * @throws NullPointerException if the argument is null
     */
    public boolean contains(Box<P> other) {
        return other.within(this);
    }

    /**
     * Returns true if the position lies in the closed interval on every axis of this box.
     * An empty box, an empty position, or a non-finite ordinate gives false.
     * @throws IllegalArgumentException if the position class differs from that of the CRS or
     *         the populated box and position have different axis units
     */
    public boolean contains(P p) {
        if (!p.getClass().equals(this.getCoordinateReferenceSystem().getPositionClass()))
            throw new IllegalArgumentException("Position and box have different position types");
        if (isEmpty() || p.isEmpty()) return false;
        lowerLeft.domain.requireSameUnits(p.domain);
        for(int i = 0; i < getCoordinateDimension(); i++) {
            double coordinate = p.getCoordinate(i);
            if (!(lowerLeft.getCoordinate(i) <= coordinate && coordinate <= upperRight.getCoordinate(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns true if both boxes are non-empty and their closed intervals overlap on every axis.
     * Contact at a single point counts as intersection.
     * @throws IllegalArgumentException if the boxes have different CRSs
     * @throws NullPointerException if the argument is null
     */
    public boolean intersects(Box<P> other) {
        checkSameCrs(other);
        if (isEmpty() || other.isEmpty()) return false;
        for (int i = 0; i < getCoordinateDimension(); i++) {
            if (isSeparatedOnAxis(other, i)) return false;
        }
        return true;
    }


    @SuppressWarnings("unchecked")
    public <Q extends Position> Box<Q> as(Class<Q> castToType){
        if (! castToType.isAssignableFrom(this.crs.getPositionClass()) ) {
            throw new ClassCastException(format("Can't cast a %s to a %s", this.crs.getPositionClass().getName(),
                    castToType.getName()));
        }
        return (Box<Q>)this;
    }


    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;

        Box<?> envelope = (Box<?>) o;

        if ( !Objects.equals( crs, envelope.crs ) ) return false;
        if (this.isEmpty() && envelope.isEmpty()) return true;
        if ( !Objects.equals( lowerLeft, envelope.lowerLeft ) ) return false;
		return Objects.equals( upperRight, envelope.upperRight );
	}

    @Override
    public int hashCode() {
        int result = crs != null ? crs.hashCode() : 0;
        result = 31 * result + (lowerLeft != null ? lowerLeft.hashCode() : 0);
        result = 31 * result + (upperRight != null ? upperRight.hashCode() : 0);
        return result;
    }

}
