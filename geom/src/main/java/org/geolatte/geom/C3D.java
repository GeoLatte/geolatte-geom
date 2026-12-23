package org.geolatte.geom;

/**
 * A cartesian {@code Position} having an z-value.
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 2/19/14
 */
public class C3D extends C2D {

    private final double z;

    C3D(CoordinateDomain units, double[] coordinates, int offset) {
        super(units, coordinates, offset);
        this.z = coordinates.length == 0 ? Double.NaN : coordinates[offset + 2];
    }

    public C3D() {
        super();
        this.z = Double.NaN;
    }

    public C3D(double x, double y, double z) {
        super(CoordinateDomain.CARTESIAN, x, y);
        this.z = z;
    }


    public double getZ() {
        return z;
    }

    @Override
    public int getCoordinateDimension() {
        return 3;
    }

    @Override
    public double getCoordinate(int idx) {
        return idx == 2 ? z : super.getCoordinate(idx);
    }

}
