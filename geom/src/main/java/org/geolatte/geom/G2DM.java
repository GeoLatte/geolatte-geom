package org.geolatte.geom;

/**
 * A geographic {@code Position} with a measure value.
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 2/19/14
 */
public class G2DM extends G2D implements Measured {

    private final double m;


    public G2DM() {
        super();
        this.m = Double.NaN;
    }

    /** Constructs a position with longitude and latitude in degrees, as specified by {@link G2D}. */
    public G2DM(double lon, double lat, double m) {
        super(lon, lat);
        this.m = m;
    }

    G2DM(CoordinateDomain units, double[] coordinates, int offset) {
        super(units, coordinates, offset);
        this.m = coordinates.length == 0 ? Double.NaN : coordinates[offset + 2];
    }

    @Override
    public double getM() {
        return m;
    }

    @Override
    public int getCoordinateDimension() {
        return 3;
    }

    @Override
    public double getCoordinate(int idx) {
        return idx == 2 ? m : super.getCoordinate(idx);
    }

}
