package org.geolatte.geom;

import org.geolatte.geom.crs.AngularUnit;
import org.geolatte.geom.crs.CoordinateReferenceSystem;
import org.geolatte.geom.crs.LinearUnit;
import org.geolatte.geom.crs.Unit;
import org.geolatte.geom.crs.Units;

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;

/**
 * Defines the units of a position's ordinates and the rules for validating its horizontal coordinates.
 * Both Cartesian and geographic coordinates require finite horizontal ordinates. A geographic
 * domain also checks longitude and latitude against the limits in their respective angular units
 * and normalizes longitude.
 */
abstract sealed class CoordinateDomain implements Serializable permits CartesianCoordinateDomain, GeographicCoordinateDomain {
    @Serial
    private static final long serialVersionUID = 1L;

    static final CoordinateDomain CARTESIAN = new CartesianCoordinateDomain(Units.METER, Units.METER, Units.METER, Units.METER);
    static final CoordinateDomain DEGREES = new GeographicCoordinateDomain(Units.DEGREE, Units.DEGREE, Units.METER, Units.METER);

    private final Unit zUnit;
    private final Unit mUnit;

    CoordinateDomain(Unit z, Unit m) {
        zUnit = Objects.requireNonNull(z);
        mUnit = Objects.requireNonNull(m);
    }

    abstract Unit xUnit();
    abstract Unit yUnit();
    final Unit zUnit() { return zUnit; }
    final Unit mUnit() { return mUnit; }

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
        Unit x = null, y = null, z = Units.METER, m = Units.METER;
        for (int i = 0; i < crs.getCoordinateDimension(); i++) {
            var axis = crs.getAxis(i);
            switch (axis.getNormalOrder()) {
                case 0 -> x = axis.getUnit();
                case 1 -> y = axis.getUnit();
                case 2 -> z = axis.getUnit();
                case 3 -> m = axis.getUnit();
            }
        }
        if (cartesian && x instanceof LinearUnit east && y instanceof LinearUnit north) {
            if (Units.METER.equals(x) && Units.METER.equals(y)) return CARTESIAN.withOptionalUnits(z, m);
            return new CartesianCoordinateDomain(east, north, z, m);
        }
        if (!cartesian && x instanceof AngularUnit longitude && y instanceof AngularUnit latitude) {
            if (Units.DEGREE.equals(x) && Units.DEGREE.equals(y)) return DEGREES.withOptionalUnits(z, m);
            return new GeographicCoordinateDomain(longitude, latitude, z, m);
        }
        throw new IllegalArgumentException("Invalid horizontal units for " + crs.getPositionClass());
    }

    final double normalizeX(double x, double y) {
        if (!Double.isFinite(x) || !Double.isFinite(y)) throw new IllegalArgumentException("X and Y must be finite");
        return normalizeFiniteX(x, y);
    }

    abstract double normalizeFiniteX(double x, double y);

    final CoordinateDomain withOptionalUnits(Unit z, Unit m) {
        return zUnit.equals(z) && mUnit.equals(m) ? this : withZM(z, m);
    }

    abstract CoordinateDomain withZM(Unit z, Unit m);

    private boolean sameHorizontalUnits(CoordinateDomain other) {
        return getClass() == other.getClass() && xUnit().equals(other.xUnit()) && yUnit().equals(other.yUnit());
    }

    final void requireSameHorizontalUnits(CoordinateDomain other) {
        if (!sameHorizontalUnits(other)) throw new IllegalArgumentException("Incompatible horizontal units");
    }

    final void requireSameUnits(CoordinateDomain other) {
        if (!equals(other)) throw new IllegalArgumentException("Incompatible coordinate units");
    }

    @Override
    public final boolean equals(Object obj) {
        return this == obj || obj instanceof CoordinateDomain other && sameHorizontalUnits(other)
                && zUnit.equals(other.zUnit) && mUnit.equals(other.mUnit);
    }

    @Override
    public final int hashCode() {
        int hash = 31 * xUnit().hashCode() + yUnit().hashCode();
        return 31 * (31 * hash + zUnit.hashCode()) + mUnit.hashCode();
    }
}
