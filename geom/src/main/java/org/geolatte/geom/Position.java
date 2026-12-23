package org.geolatte.geom;

/**
 * Represents a position in a coordinate system.
 *
 * <p>A {@code Position} has one ordinate for each axis, stored in fields of its class. A non-empty position with horizontal axes requires finite X and Y.
 * Empty positions store no ordinates. Vertical-only and measure-only positions have one ordinate.</p>
 *
 * <p>The order of coordinates must follow the order: x, y, z, measure (easting,
 * northing, altitude, measure) for coordinates in a projected coordinate reference system, or
 * longitude, latitude, altitude, measure for coordinates in a geographic coordinate reference system.
 * </p>
 *
 * <p> Usually the first coordinate value (X or Lon) increases along an EAST axis direction, and the second (Y or Lat)
 * along an NORTH axis direction. In some projected coordinate systems, such as those used in South Africa,
 * the orientation is WEST for the first and SOUTH for the second coordinate value. To be sure of the interpretation
 * of the first and second coordinate, you can inspect the {@code CoordinateReferenceSystem} used with the
 * {@code Position}.
 * </p>
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 2/19/14
 */
abstract public class Position{

    private static final double[] EMPTY_COORDINATES = new double[0];
    final CoordinateDomain domain;

    /**
     * Constructs an instance for a subclass that stores its own ordinates, in metres.
     */
    protected Position() {
        this(CoordinateDomain.CARTESIAN);
    }

    Position(CoordinateDomain domain) {
        this.domain = domain;
    }

    /**
     * Copies the coordinates of this position in normal order. For a nonempty position,
     * a null or undersized destination causes a new array to be allocated. Any elements
     * beyond the coordinate dimension in a larger destination retain their values.
     *
     * <p>An empty position always returns a zero-length array. It reuses a zero-length
     * destination if supplied and leaves a nonempty destination untouched.</p>
     *
     * @param dest the recipient of the coordinates of this instance (if large enough)
     * @return an array (possibly the same instance as specified by dest) holding the coordinates of this {@code Position}
     */
    public double[] toArray(double[] dest) {
        if (isEmpty()) {
            return dest != null && dest.length == 0 ? dest : EMPTY_COORDINATES;
        }
        int dim = getCoordinateDimension();
        if (dest == null || dest.length < dim) {
            dest = new double[dim];
        }
        for (int i = 0; i < dim; i++) {
            dest[i] = getCoordinate(i);
        }
        return dest;
    }

    public abstract int getCoordinateDimension();

    public abstract boolean isEmpty();

    /**
     * Returns the coordinate at the specified index
     *
     * <p>Note that the index here refers to the coordinates ordered in a normalized order.</p>
     *
     * @param idx the index of the coordinate (0-based)
     * @return the coordinate in its stored unit, or NaN for an empty position.
     */
    public abstract double getCoordinate(int idx);

    /** The failure of {@link #getCoordinate(int)} for an index outside the dimension of a non-empty position. */
    static ArrayIndexOutOfBoundsException noSuchCoordinate(int idx, int dimension) {
        return new ArrayIndexOutOfBoundsException("Index " + idx + " out of bounds for length " + dimension);
    }

    /** Compares the runtime class, stored ordinates, and, for non-empty positions, units on all corresponding axes. */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Position other = (Position) o;
        boolean empty = isEmpty();
        if (empty != other.isEmpty()) return false;
        if (empty) return true;
        for (int i = 0, dim = getCoordinateDimension(); i < dim; i++) {
            // NaN equals NaN, and the two signed zeros differ
            if (Double.doubleToLongBits(getCoordinate(i)) != Double.doubleToLongBits(other.getCoordinate(i))) {
                return false;
            }
        }
        return domain.equals(other.domain);
    }

    @Override
    public int hashCode() {
        int ordinates = 1;
        if (isEmpty()) return 31 * getClass().hashCode() + ordinates;
        for (int i = 0, dim = getCoordinateDimension(); i < dim; i++) {
            ordinates = 31 * ordinates + Double.hashCode(getCoordinate(i));
        }
        return 31 * (31 * getClass().hashCode() + ordinates) + domain.hashCode();
    }

    @Override
    public String toString() {
        if (isEmpty()) return "[]";
        StringBuilder text = new StringBuilder("[");
        for (int i = 0, dim = getCoordinateDimension(); i < dim; i++) {
            if (i > 0) text.append(", ");
            text.append(getCoordinate(i));
        }
        return text.append(']').toString();
    }
}
