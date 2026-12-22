package org.geolatte.geom;

/**
 * A geographic {@code Position} with a measure value.
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 2/19/14
 */
public class G2DM extends G2D implements Measured {


    public G2DM() {
        super();
    }

    /** Constructs a position with longitude and latitude in degrees, as specified by {@link G2D}. */
    public G2DM(double lon, double lat, double m) {
        super(lon, lat, m);
    }

    G2DM(CoordinateDomain units, double[] coordinates, int offset) {
        super(units, coordinates, offset);
    }

    @Override
    public double getM() {
        return getCoordinate(2);
    }

    @Override
    public int getCoordinateDimension() {
        return 3;
    }
}
