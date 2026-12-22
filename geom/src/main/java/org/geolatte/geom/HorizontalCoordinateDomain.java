package org.geolatte.geom;

import org.geolatte.geom.crs.Unit;

import java.io.Serial;
import java.io.Serializable;

/** Reads the original serialized domain in position factories and sequences. */
record HorizontalCoordinateDomain(double halfTurn, double pole, Unit xLinearUnit, Unit yLinearUnit,
                                  Unit zUnit, Unit mUnit) implements Serializable {
    @Serial
    private Object readResolve() {
        return new CoordinateDomain(halfTurn, pole, xLinearUnit, yLinearUnit, zUnit, mUnit);
    }
}
