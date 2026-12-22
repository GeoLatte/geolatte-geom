package org.geolatte.geom;

import org.geolatte.geom.crs.CoordinateReferenceSystem;
import org.geolatte.geom.crs.AngularUnit;
import org.geolatte.geom.crs.Unit;

import java.io.Serializable;

/** Horizontal limits in the native units of a coordinate tuple. */
record HorizontalCoordinateDomain(double halfTurn, double pole) implements Serializable {
    static final HorizontalCoordinateDomain CARTESIAN = new HorizontalCoordinateDomain(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY);
    static final HorizontalCoordinateDomain DEGREES = new HorizontalCoordinateDomain(180, 90);

    static HorizontalCoordinateDomain of(PositionFactory<?> factory) {
        if (factory instanceof GeographicPositionFactory<?> geographic) return geographic.units();
        return G2D.class.isAssignableFrom(factory.forClass()) ? DEGREES : CARTESIAN;
    }

    static HorizontalCoordinateDomain of(CoordinateReferenceSystem<?> crs) {
        if (!G2D.class.isAssignableFrom(crs.getPositionClass())) return CARTESIAN;
        double longitude = 0, latitude = 0;
        for (int i = 0; i < crs.getCoordinateDimension(); i++) {
            var axis = crs.getAxis(i);
            if (axis.getNormalOrder() == 0) longitude = halfTurn(axis.getUnit());
            if (axis.getNormalOrder() == 1) latitude = halfTurn(axis.getUnit()) / 2;
        }
        if (longitude == 0 || latitude == 0) throw new IllegalArgumentException("Missing geographic axis");
        return longitude == 180 && latitude == 90 ? DEGREES : new HorizontalCoordinateDomain(longitude, latitude);
    }

    private static double halfTurn(Unit unit) {
        if (unit instanceof AngularUnit angular) return angular.getHalfTurn();
        throw new IllegalArgumentException("Expected an angular unit: " + unit);
    }

    double normalizeX(double x, double y) {
        if (!Double.isFinite(x) || !Double.isFinite(y)) {
            throw new IllegalArgumentException("X and Y must be finite");
        }
        if (y < -pole || y > pole) throw new IllegalArgumentException("Latitude outside its allowed range: " + y);
        double turn = 2 * halfTurn;
        if (x < -halfTurn || x > turn) throw new IllegalArgumentException("Longitude outside its allowed range: " + x);
        return x > halfTurn ? x - turn : x;
    }

    void requireSameUnits(HorizontalCoordinateDomain other) {
        if (!equals(other)) throw new IllegalArgumentException("Incompatible horizontal coordinate units");
    }
}
