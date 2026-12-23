package org.geolatte.geom.crs;

import java.io.Serial;

/**
 * Angular units
 *
 * Created by Karel Maesen, Geovise BVBA on 28/11/14.
 */
public class AngularUnit extends Unit {

    @Serial
    private static final long serialVersionUID = 7237535316880693721L;

    /**
     * Creates an instance.
     *
     * @param crsId
     * @param name
     * @param conversionFactor
     */
    public AngularUnit(CrsId crsId, String name, double conversionFactor) {
        super(crsId, name, conversionFactor);
    }

    /** Returns the number of these units in a half turn. */
    public double getHalfTurn() {
        double factor = getConversionFactor();
        double halfTurn = Math.PI / factor;
        if (!(halfTurn > 0) || !Double.isFinite(2 * halfTurn)) {
            throw new IllegalArgumentException("Invalid angular unit: " + this);
        }
        // WKT definitions round the radians-per-unit factor. Keep the conventional endpoints exact.
        if (Math.abs(factor - Math.PI / 180) <= 8 * Math.ulp(Math.PI / 180)) return 180;
        if (Math.abs(factor - Math.PI / 200) <= 8 * Math.ulp(Math.PI / 200)) return 200;
        return halfTurn;
    }

    @Override
    public boolean isAngular() {
        return true;
    }

}
