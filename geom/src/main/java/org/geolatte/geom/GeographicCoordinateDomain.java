package org.geolatte.geom;

import org.geolatte.geom.crs.AngularUnit;
import org.geolatte.geom.crs.Unit;

import java.io.Serial;

final class GeographicCoordinateDomain extends CoordinateDomain {
    @Serial
    private static final long serialVersionUID = 1L;

    private final AngularUnit longitudeUnit;
    private final AngularUnit latitudeUnit;
    private final transient double halfTurn;
    private final transient double pole;

    GeographicCoordinateDomain(AngularUnit longitude, AngularUnit latitude, Unit z, Unit m) {
        super(z, m);
        longitudeUnit = longitude;
        latitudeUnit = latitude;
        halfTurn = longitude.getHalfTurn();
        pole = latitude.getHalfTurn() / 2;
    }

    @Serial
    private Object readResolve() {
        return new GeographicCoordinateDomain(longitudeUnit, latitudeUnit, zUnit(), mUnit());
    }

    @Override
    AngularUnit xUnit() {
        return longitudeUnit;
    }

    @Override
    AngularUnit yUnit() {
        return latitudeUnit;
    }

    @Override
    CoordinateDomain withZM(Unit z, Unit m) {
        return new GeographicCoordinateDomain(longitudeUnit, latitudeUnit, z, m);
    }

    @Override
    double normalizeFiniteX(double x, double y) {
        if (y < -pole || y > pole) throw new IllegalArgumentException("Latitude outside its allowed range: " + y);
        double turn = 2 * halfTurn;
        if (x < -halfTurn || x > turn) throw new IllegalArgumentException("Longitude outside its allowed range: " + x);
        return x > halfTurn ? x - turn : x;
    }
}
