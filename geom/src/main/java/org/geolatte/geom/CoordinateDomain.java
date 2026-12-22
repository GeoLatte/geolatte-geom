package org.geolatte.geom;

import org.geolatte.geom.crs.CoordinateReferenceSystem;
import org.geolatte.geom.crs.AngularUnit;
import org.geolatte.geom.crs.Unit;

import java.io.Serializable;

/** Horizontal limits and the native units of a tuple. Class-only Z and M axes use metres. */
record CoordinateDomain(double halfTurn, double pole, Unit xLinearUnit, Unit yLinearUnit, Unit zUnit, Unit mUnit) implements Serializable {
    CoordinateDomain {
        // Earlier serialized domains omitted Z and M. Their class-only default is metres.
        if (zUnit == null) zUnit = Unit.METER;
        if (mUnit == null) mUnit = Unit.METER;
    }

    private CoordinateDomain(double halfTurn, double pole, Unit x, Unit y) {
        this(halfTurn, pole, x, y, Unit.METER, Unit.METER);
    }

    static final CoordinateDomain CARTESIAN = new CoordinateDomain(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Unit.METER, Unit.METER);
    static final CoordinateDomain DEGREES = new CoordinateDomain(180, 90, null, null);

    static CoordinateDomain of(PositionFactory<?> factory) {
        if (factory instanceof PositionType.Factory<?> builtin) return builtin.domain();
        if (factory instanceof UnitAwarePositionFactory<?> factoryWithUnits) return factoryWithUnits.units();
        return G2D.class.isAssignableFrom(factory.forClass()) ? DEGREES : CARTESIAN;
    }

    static CoordinateDomain of(CoordinateReferenceSystem<?> crs) {
        // An external sequence can supply its own factory for a position class outside the built-in layouts.
        if (!PositionType.supports(crs.getPositionClass())) return fromAxes(crs);
        return of(crs.getPositionFactory());
    }

    static CoordinateDomain fromAxes(CoordinateReferenceSystem<?> crs) {
        boolean cartesian = C2D.class.isAssignableFrom(crs.getPositionClass());
        if (!cartesian && !G2D.class.isAssignableFrom(crs.getPositionClass())) return CARTESIAN;
        Unit x = null, y = null, z = Unit.METER, m = Unit.METER;
        for (int i = 0; i < crs.getCoordinateDimension(); i++) {
            var axis = crs.getAxis(i);
            if (axis.getNormalOrder() == 0) x = axis.getUnit();
            if (axis.getNormalOrder() == 1) y = axis.getUnit();
            if (axis.getNormalOrder() == 2) z = axis.getUnit();
            if (axis.getNormalOrder() == 3) m = axis.getUnit();
        }
        if (x == null || y == null) throw new IllegalArgumentException("Missing horizontal axis");
        if (cartesian) {
            if (Unit.METER.equals(x) && Unit.METER.equals(y)) return CARTESIAN.withOptionalUnits(z, m);
            return new CoordinateDomain(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, x, y, z, m);
        }
        double longitude = halfTurn(x);
        double latitude = halfTurn(y) / 2;
        return longitude == 180 && latitude == 90 ? DEGREES.withOptionalUnits(z, m)
                : new CoordinateDomain(longitude, latitude, null, null, z, m);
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

    CoordinateDomain withOptionalUnits(Unit z, Unit m) {
        if (zUnit.equals(z) && mUnit.equals(m)) return this;
        return new CoordinateDomain(halfTurn, pole, xLinearUnit, yLinearUnit, z, m);
    }

    void requireSameHorizontalUnits(CoordinateDomain other) {
        requireSameUnits(other.withOptionalUnits(zUnit, mUnit));
    }

    void requireSameUnits(CoordinateDomain other) {
        if (!equals(other)) throw new IllegalArgumentException("Incompatible coordinate units");
    }
}
