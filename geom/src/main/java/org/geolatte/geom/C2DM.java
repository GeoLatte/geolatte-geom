package org.geolatte.geom;

/**
 * A cartesian {@code Position} with a measure value.
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 2/19/14
 */
public class C2DM extends C2D implements Measured {

    private final double m;


    C2DM(CoordinateDomain units, double[] coordinates, int offset) {
        super(units, coordinates, offset);
        this.m = coordinates.length == 0 ? Double.NaN : coordinates[offset + 2];
    }

    public C2DM() {
        super();
        this.m = Double.NaN;
    }

    public C2DM(double x, double y, double m) {
        super(CoordinateDomain.CARTESIAN, x, y);
        this.m = m;
    }

    @Override
    public int getCoordinateDimension() {
        return 3;
    }

    @Override
    public double getM() {
        return m;
    }

    @Override
    public double getCoordinate(int idx) {
        return idx == 2 ? m : super.getCoordinate(idx);
    }

}
