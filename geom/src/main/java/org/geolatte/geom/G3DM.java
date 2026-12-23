package org.geolatte.geom;

/**
 * A geographic {@code Position} with both an altitude and a measure value.
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 2/19/14
 */
public class G3DM extends G3D implements Measured {

    private final double m;

    public G3DM() {
        super();
        this.m = Double.NaN;
    }

    /** Constructs a position with longitude and latitude in degrees, as specified by {@link G2D}. */
    public G3DM(double lon, double lat, double alt, double m) {
        super(lon, lat, alt);
        this.m = m;
    }

    G3DM(CoordinateDomain units, double[] coordinates, int offset) {
        super(units, coordinates, offset);
        this.m = coordinates.length == 0 ? Double.NaN : coordinates[offset + 3];
    }

    @Override
    public double getM() {
        return m;
    }

    @Override
    public int getCoordinateDimension() {
        return 4;
    }

    @Override
    public double getCoordinate(int idx) {
        return idx == 3 ? m : super.getCoordinate(idx);
    }

}
