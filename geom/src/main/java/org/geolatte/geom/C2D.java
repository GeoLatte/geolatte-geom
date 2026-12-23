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

    // x is NaN exactly when the position is empty: the horizontal ordinates of a non-empty position are finite
    private final double x;
    private final double y;

    C2D(CoordinateDomain units, double[] coordinates, int offset) {
        super(units);
        if (coordinates.length == 0) {
            this.x = Double.NaN;
            this.y = Double.NaN;
        } else {
            if (coordinates.length < 2) throw new IllegalArgumentException("Both horizontal ordinates are required");
            this.y = coordinates[offset + 1];
            this.x = units.normalizeX(coordinates[offset], this.y);
        }
    }

    C2D(CoordinateDomain units, double x, double y) {
        super(units);
        this.y = y;
        this.x = units.normalizeX(x, y);
    }

    /**
     * Constructs an empty instance
     */
    public C2D() {
        super(CoordinateDomain.CARTESIAN);
        this.x = Double.NaN;
        this.y = Double.NaN;
    }

    /**
     * Constructs an instance with the specified x (EASTING or WESTING) or y (NORTHING or SOUTHING) coordinates
     *
     * @throws IllegalArgumentException if either ordinate is non-finite
     * @param x coordinate for axis in EAST or WEST direction
     * @param y coordinate for axis in NORTH or SOUTH direction
     */
    public C2D(double x, double y) {
        this(CoordinateDomain.CARTESIAN, x, y);
    }

    @Override
    public boolean isEmpty() {
        return x != x;
    }

    @Override
    public double getCoordinate(int idx) {
        if (isEmpty()) return Double.NaN;
        switch (idx) {
            case 0: return x;
            case 1: return y;
            default: throw noSuchCoordinate(idx, getCoordinateDimension());
        }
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
        return x;
    }

    /**
     * Returns the coordinate for NORTH (SOUTH) axis direction
     *
     * @return the coordinate for NORTH (SOUTH) axis direction
     */
    public double getY() {
        return y;
    }

}
