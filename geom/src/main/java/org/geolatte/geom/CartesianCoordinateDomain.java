package org.geolatte.geom;

import org.geolatte.geom.crs.LinearUnit;
import org.geolatte.geom.crs.Unit;

import java.io.Serial;

final class CartesianCoordinateDomain extends CoordinateDomain {
    @Serial
    private static final long serialVersionUID = 1L;

    private final LinearUnit xUnit;
    private final LinearUnit yUnit;

    CartesianCoordinateDomain(LinearUnit x, LinearUnit y, Unit z, Unit m) {
        super(z, m);
        xUnit = x;
        yUnit = y;
    }

    @Override
    LinearUnit xUnit() {
        return xUnit;
    }

    @Override
    LinearUnit yUnit() {
        return yUnit;
    }

    @Override
    CoordinateDomain withZM(Unit z, Unit m) {
        return new CartesianCoordinateDomain(xUnit, yUnit, z, m);
    }

    @Override
    double normalizeFiniteX(double x, double y) {
        return x;
    }
}
