/*
 * This file is part of the GeoLatte project.
 *
 *     GeoLatte is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU Lesser General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     GeoLatte is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU Lesser General Public License for more details.
 *
 *     You should have received a copy of the GNU Lesser General Public License
 *     along with GeoLatte.  If not, see <http://www.gnu.org/licenses/>.
 *
 * Copyright (C) 2010 - 2012 and Ownership of code is shared by:
 * Qmino bvba - Romeinsestraat 18 - 3001 Heverlee  (http://www.qmino.com)
 * Geovise bvba - Generaal Eisenhowerlei 9 - 2140 Antwerpen (http://www.geovise.com)
 */

package org.geolatte.geom;

import java.util.Objects;
import java.util.function.BiPredicate;

/** Ordered, structural geometry comparison. Both operands may be null. */
@FunctionalInterface
public interface GeometryEquality {

    boolean equals(Geometry<?> first, Geometry<?> second);

    /** Uses the same exact comparison as {@link Geometry#equals(Object)}. */
    static GeometryEquality exact() {
        return StructuralEquality.EXACT;
    }

    /** Applies the same absolute tolerance to every ordinate. */
    static GeometryEquality withinTolerance(double tolerance) {
        return withinTolerance(tolerance, tolerance, tolerance);
    }

    /**
     * Compares corresponding ordinates in their stored units, including the tolerance boundary.
     * XY applies independently to both horizontal axes. Z and M apply only to their respective axes.
     * Signed zeros match, NaNs match each other, and infinities match only with the same sign.
     * Geometry type, position class, CRS, and component order must agree as for exact equality.
     * @throws IllegalArgumentException if any tolerance is negative or non-finite
     */
    static GeometryEquality withinTolerance(double xyTolerance, double zTolerance, double mTolerance) {
        var tolerance = new OrdinateTolerances(xyTolerance, zTolerance, mTolerance);
        return new StructuralEquality(tolerance::matches);
    }
}

record StructuralEquality(BiPredicate<PositionSequence<?>, PositionSequence<?>> positions) implements GeometryEquality {
    static final GeometryEquality EXACT = new StructuralEquality(Objects::equals);

    @Override
    public boolean equals(Geometry<?> first, Geometry<?> second) {
        if (first == second) return true;
        if (first == null || second == null || first.getGeometryType() != second.getGeometryType()
                || first.getPositionClass() != second.getPositionClass()
                || !first.getCoordinateReferenceSystem().equals(second.getCoordinateReferenceSystem())) return false;
        if (first.isEmpty() || second.isEmpty()) return first.isEmpty() && second.isEmpty();
        if (first instanceof Complex<?, ?> left) {
            if (!(second instanceof Complex<?, ?> right)) return false;
            if (left.getNumGeometries() != right.getNumGeometries()) return false;
            var members = right.iterator();
            for (var member : left) {
                if (!equals(member, members.next())) return false;
            }
            return true;
        }
        return !(second instanceof Complex<?, ?>) && positions.test(first.getPositions(), second.getPositions());
    }
}

record OrdinateTolerances(double xy, double z, double m) {
    OrdinateTolerances {
        validate(xy);
        validate(z);
        validate(m);
    }

    private static void validate(double tolerance) {
        if (!Double.isFinite(tolerance) || tolerance < 0) {
            throw new IllegalArgumentException("Expected a finite non-negative tolerance: " + tolerance);
        }
    }

    boolean matches(PositionSequence<?> first, PositionSequence<?> second) {
        if (first.size() != second.size()) return false;
        var left = new AbstractPositionSequence.CoordinateCursor(first);
        var right = new AbstractPositionSequence.CoordinateCursor(second);
        int measure = first.getPositionFactory().getMComponentIndex();
        for (int i = 0; i < first.size(); i++) {
            double[] a = left.next();
            double[] b = right.next();
            for (int axis = 0; axis < a.length; axis++) {
                double tolerance = axis < 2 ? xy : (axis == measure ? m : z);
                if (!within(a[axis], b[axis], tolerance)) return false;
            }
        }
        return true;
    }

    private static boolean within(double first, double second, double tolerance) {
        return Double.compare(first, second) == 0 || Math.abs(first - second) <= tolerance;
    }
}
