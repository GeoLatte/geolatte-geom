package org.geolatte.geom;

/**
 * A geographic {@code Position} with both an altitude and a measure value.
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 2/19/14
 */
public class G3DM extends G3D implements Measured {

    public G3DM() {
        super();
    }

    /** Constructs a position with longitude and latitude in degrees, as specified by {@link G2D}. */
    public G3DM(double lon, double lat, double alt, double m) {
        super(lon, lat, alt, m);
    }

    G3DM(CoordinateDomain units, double[] coordinates, int offset) {
        super(units, coordinates, offset);
    }

    @Override
    public double getM() {
        return getCoordinate(3);
    }

    @Override
    public int getCoordinateDimension() {
        return 4;
    }

}
