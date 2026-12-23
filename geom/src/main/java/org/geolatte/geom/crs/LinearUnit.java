package org.geolatte.geom.crs;

import java.io.Serial;

/**
 * Created by Karel Maesen, Geovise BVBA on 28/11/14.
 */
public class LinearUnit extends Unit {

    @Serial
    private static final long serialVersionUID = 1601800706482028051L;

    /**
     * Creates an instance.
     *
     * @param crsId
     * @param name
     * @param conversionFactor
     */
    public LinearUnit(CrsId crsId, String name, double conversionFactor) {
        super(crsId, name, conversionFactor);
    }

    @Override
    public boolean isAngular() {
        return false;
    }

}
