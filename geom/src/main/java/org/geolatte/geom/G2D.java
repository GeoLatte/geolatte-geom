package org.geolatte.geom;

/**
 * A geographic position in longitude, latitude order. Direct constructors (including
 * those of subclasses), the geographic DSL, and class-only factories and builders
 * take degrees. Latitude must be in [-90°, 90°] and longitude in [-180°, 360°],
 * inclusive. Longitudes above 180° are reduced by 360°. Both signs of 180° are retained.
 *
 * <p>With {@link Positions#mkPosition(org.geolatte.geom.crs.CoordinateReferenceSystem, double...)}
 * or a CRS-aware {@link PositionSequenceBuilders} builder, each horizontal ordinate
 * uses its geographic axis unit, including in compound CRSs. The same angular limits
 * apply in those units. For example, 300 grads is stored as −100 grads.
 * Getters, array access, sequence iteration and indexed reads all return the stored
 * units. A non-empty geographic position added to a geometry or builder must use
 * matching horizontal units.</p>
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 2/19/14
 */
public class G2D extends Position {


    /**
     * Constructs an empty instance
     */
    public G2D() {
        this(CoordinateDomain.DEGREES);
    }

    /**
     * Constructs an instance with the specified longitude and latitude
     *
     * @param lon longitude in degrees
     * @param lat latitude in degrees
     * @throws IllegalArgumentException if either angle is outside the accepted range or non-finite
     */
    public G2D(double lon, double lat) {
        this(CoordinateDomain.DEGREES, lon, lat);
    }

    /**
     * Constructs an instance from the specified coordinates.
     *
     * It expects first the longitude, then the latitude coordinate
     * @param coords
     */
    protected G2D(double... coords) {
        this(CoordinateDomain.DEGREES, coords);
    }

    /**
     * Returns the normalized longitude in the construction unit
     * @return the normalized longitude in the construction unit
     */
    public double getLon() {
        return getCoordinate(0);
    }

    /**
     * Returns the latitude in the construction unit
     * @return the latitude in the construction unit
     */
    public double getLat() {
        return getCoordinate(1);
    }

    G2D(CoordinateDomain units, double[] coordinates, int offset) {
        super(units, coordinates, offset);
    }

    G2D(CoordinateDomain units, double... coordinates) {
        super(units, coordinates);
    }

    @Override
    public int getCoordinateDimension() {
        return 2;
    }

}
