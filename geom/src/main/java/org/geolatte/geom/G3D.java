package org.geolatte.geom;

/**
 * A geographic {@code Position} with an altitude.
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 2/19/14
 */
public class G3D extends G2D {

    private final double height;

    public G3D() {
        super();
        this.height = Double.NaN;
    }

    /** Constructs a position with longitude and latitude in degrees, as specified by {@link G2D}. */
    public G3D(double lon, double lat, double alt) {
        super(lon, lat);
        this.height = alt;
    }


    public double getHeight() {
        return height;
    }

    G3D(CoordinateDomain units, double[] coordinates, int offset) {
        super(units, coordinates, offset);
        this.height = coordinates.length == 0 ? Double.NaN : coordinates[offset + 2];
    }

    @Override
    public int getCoordinateDimension() {
        return 3;
    }

    @Override
    public double getCoordinate(int idx) {
        return idx == 2 ? height : super.getCoordinate(idx);
    }

}
