package org.geolatte.geom;

import java.io.Serial;
import java.io.Serializable;

/** Reads position sequences serialized before Cartesian positions retained their horizontal units. */
record GeographicPositionFactory<P extends Position>(PositionFactory<P> base, CoordinateDomain units)
        implements Serializable {
    @Serial
    private Object readResolve() {
        return new UnitAwarePositionFactory<>(base, units);
    }
}
