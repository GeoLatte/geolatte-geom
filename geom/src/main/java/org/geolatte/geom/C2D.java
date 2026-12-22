package org.geolatte.geom;

/**
 * A position in a Cartesian coordinate reference system. Constructors use metres for X and Y.
 * Use {@link Positions#mkPosition(org.geolatte.geom.crs.CoordinateReferenceSystem, double...)}
 * to supply coordinates in the linear units of a particular CRS.
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 2/19/14
 */
public class C2D extends Position {

    C2D(CoordinateDomain units, double[] coordinates, int offset) {
        super(units, coordinates, offset);
    }

    /**
     * Constructs an empty instance
     */
    public C2D() {
        super();
    }

    /**
     * Constructs an instance with the specified x (EASTING or WESTING) or y (NORTHING or SOUTHING) coordinates
     *
     * @throws IllegalArgumentException if either ordinate is non-finite
     * @param x coordinate for axis in EAST or WEST direction
     * @param y coordinate for axis in NORTH or SOUTH direction
     */
    public C2D(double x, double y) {
        super(x, y);
    }

    protected C2D(double... coords) {
        super(coords);
    }

    @Override
    public int getCoordinateDimension() {
        return 2;
    }

    /**
     * Returns the coordinate for EAST (WEST) axis direction
     *
     * @return the coordinate for EAST (WEST) axis direction
     */
    public double getX() {
        return getCoordinate(0);
    }

    /**
     * Returns the coordinate for NORTH (SOUTH) axis direction
     *
     * @return the coordinate for NORTH (SOUTH) axis direction
     */
    public double getY() {
        return getCoordinate(1);
    }

}
