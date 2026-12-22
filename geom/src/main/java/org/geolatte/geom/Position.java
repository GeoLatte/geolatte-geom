package org.geolatte.geom;

import org.geolatte.geom.crs.CoordinateReferenceSystem;
import org.geolatte.geom.crs.CoordinateSystemAxis;

import java.util.Arrays;

/**
 * Represents a position in a coordinate system.
 *
 * <p>A {@code Position} is represented by an array of coordinates. A non-empty position with horizontal axes requires finite X and Y.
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
    private final double[] coords;
    final CoordinateDomain domain;

    /**
     * Constructs an instance with the specified coordinates
	 */
    protected Position(double... coords) {
        this(CoordinateDomain.CARTESIAN, coords);
    }

    Position(CoordinateDomain domain, double... coords) {
        this(domain, coords, 0);
    }

    Position(CoordinateDomain domain, double[] coords, int offset) {
        this.domain = domain;
        this.coords = coords.length == 0 ? EMPTY_COORDINATES : Arrays.copyOfRange(coords, offset, offset + getCoordinateDimension());
        if (this.coords.length >= 2) {
            if (coords.length < 2) throw new IllegalArgumentException("Both horizontal ordinates are required");
            this.coords[0] = domain.normalizeX(this.coords[0], this.coords[1]);
        }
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
        System.arraycopy(this.coords, 0, dest, 0, dim);
        return dest;
    }


    public abstract int getCoordinateDimension();

    public boolean isEmpty() {
        return this.coords.length == 0;
    }

    /**
     * Returns the coordinate at the specified index
     *
     * <p>Note that the index here refers to the coordinates ordered in a normalized order.</p>
     *
     * @param idx the index of the coordinate (0-based)
     * @return the coordinate in its stored unit, or NaN for an empty position.
     */
    public double getCoordinate(int idx) {
        return isEmpty() ? Double.NaN : this.coords[idx];
    }

    /**
     * Gets the coordinate value for the specified axis
     *
     *
     * @param axis the CoordinateSystemAxis for which to get the coordinate
     * @return the coordinate value for the specified axis
     * @throws IllegalArgumentException if the specified axis is not present in the {@code CoordinateReferenceSystem}
     *                                  of this instance
     *
     * @deprecated Use {@code getCoordinate(CoordinateSystemAxis axis)}
     *
     */
    @Deprecated
    public double getCoordinate(CoordinateSystemAxis axis, CoordinateReferenceSystem<?> crs) {
        int idx = crs.getAxisIndex(axis);
        if (idx == -1) throw new IllegalArgumentException("Not an axis of this coordinate reference system.");
        return getCoordinate(axis.getNormalOrder());
    }

    public double getCoordinate(CoordinateSystemAxis axis) {
        return getCoordinate(axis.getNormalOrder());
    }

    /** Compares the runtime class, stored ordinates, and, for non-empty positions, units on all corresponding axes. */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Position other = (Position) o;
        return Arrays.equals(coords, other.coords) && (isEmpty() || domain.equals(other.domain));
    }

    @Override
    public int hashCode() {
        int hash = 31 * getClass().hashCode() + Arrays.hashCode(coords);
        return isEmpty() ? hash : 31 * hash + domain.hashCode();
    }

    @Override
    public String toString() {
        return Arrays.toString(coords);
    }
}
