package org.geolatte.geom;

/**
 * A cartesian {@code Position} with both an z and a measure value.
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 2/19/14
 */
public class C3DM extends C3D implements Measured {

    private final double m;

    C3DM(CoordinateDomain units, double[] coordinates, int offset) {
        super(units, coordinates, offset);
        this.m = coordinates.length == 0 ? Double.NaN : coordinates[offset + 3];
    }

    public C3DM() {
        super();
        this.m = Double.NaN;
    }

    public C3DM(double x, double y, double z, double m) {
        super(x, y, z);
        this.m = m;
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
