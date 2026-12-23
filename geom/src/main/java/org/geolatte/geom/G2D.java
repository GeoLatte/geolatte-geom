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

    // lon is NaN exactly when the position is empty: the horizontal ordinates of a non-empty position are finite
    private final double lon;
    private final double lat;


    /**
     * Constructs an empty instance
     */
    public G2D() {
        super(CoordinateDomain.DEGREES);
        this.lon = Double.NaN;
        this.lat = Double.NaN;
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
     * Returns the normalized longitude in the construction unit
     * @return the normalized longitude in the construction unit
     */
    public double getLon() {
        return lon;
    }

    /**
     * Returns the latitude in the construction unit
     * @return the latitude in the construction unit
     */
    public double getLat() {
        return lat;
    }

    G2D(CoordinateDomain units, double[] coordinates, int offset) {
        super(units);
        if (coordinates.length == 0) {
            this.lon = Double.NaN;
            this.lat = Double.NaN;
        } else {
            if (coordinates.length < 2) throw new IllegalArgumentException("Both horizontal ordinates are required");
            this.lat = coordinates[offset + 1];
            this.lon = units.normalizeX(coordinates[offset], this.lat);
        }
    }

    G2D(CoordinateDomain units, double lon, double lat) {
        super(units);
        this.lat = lat;
        this.lon = units.normalizeX(lon, lat);
    }

    @Override
    public boolean isEmpty() {
        return lon != lon;
    }

    @Override
    public double getCoordinate(int idx) {
        if (isEmpty()) return Double.NaN;
        switch (idx) {
            case 0: return lon;
            case 1: return lat;
            default: throw noSuchCoordinate(idx, getCoordinateDimension());
        }
    }

    @Override
    public int getCoordinateDimension() {
        return 2;
    }

}
