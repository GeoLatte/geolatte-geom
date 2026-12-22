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
 * Copyright (C) 2010 - 2014 and Ownership of code is shared by:
 * Qmino bvba - Romeinsestraat 18 - 3001 Heverlee  (http://www.qmino.com)
 * Geovise bvba - Generaal Eisenhowerlei 9 - 2140 Antwerpen (http://www.geovise.com)
 */

package org.geolatte.geom;

import org.geolatte.geom.crs.CoordinateReferenceSystem;
import org.geolatte.geom.crs.Unit;

import java.util.Arrays;

/**
 * Factories for creating Positions.
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 4/3/14
 */
public class Positions {

	/**
	 * Creates a position by class. Cartesian X and Y are in metres. Geographic longitude and latitude are in degrees
	 * and follow the ranges and normalization of {@link G2D}.
	 * <p/>
	 * The coordinates array should be in normalized order. See
	 * {@link Position}
	 *
	 * @param coordinates the coordinates of the position
	 *
	 * @return the {@code Position} with the specified coordinates.
	 */
	public static <P extends Position> P mkPosition(Class<P> pClass, double... coordinates) {
		PositionFactory<P> factory = getFactoryFor( pClass );
		return factory.mkPosition( coordinates );
	}

    /**
     * Creates a position using the axis units of the supplied CRS, including the
     * geographic base of a compound CRS. Supply longitude before latitude. Geographic limits
     * and normalization are described by {@link G2D}. Getters retain the supplied units.
     * @throws IllegalArgumentException if a horizontal ordinate is non-finite or outside its angular range
     */
    public static <P extends Position> P mkPosition(CoordinateReferenceSystem<P> crs, double... coordinates) {
        return getFactoryFor(crs).mkPosition(coordinates);
    }

    /** Returns the factory for the position type and axis units of the CRS. */
    public static <P extends Position> PositionFactory<P> getFactoryFor(CoordinateReferenceSystem<P> crs) {
        return crs.getPositionFactory();
    }

    /** Returns a factory for the runtime type and axis units of the given position. */
    @SuppressWarnings("unchecked")
    public static <P extends Position> PositionFactory<P> getFactoryFor(P position) {
        return inUnits(getFactoryFor((Class<P>) position.getClass()), position.domain);
    }

    /**
     * Adapts a position factory to interpret supplied ordinates in the requested axis units.
     * Callers supply values already expressed in those units.
     *
     * @param factory the factory that defines the position type and coordinate layout
     * @param units the coordinate domain to use when constructing positions
     * @param <P> the position type
     * @return the original factory if its domain already matches, or a factory for the same
     *         position type and layout in the requested domain
     */
    static <P extends Position> PositionFactory<P> inUnits(PositionFactory<P> factory, CoordinateDomain units) {
        if (units.equals(CoordinateDomain.of(factory))) return factory;
        if (factory instanceof PositionType.Factory<P> builtin) return builtin.inDomain(units);
        return new UnitAwarePositionFactory<>(factory, units);
    }

	/**
	 * Tests whether two positions coincide in the horizontal plane, i.e. have equal first (X or longitude) and
	 * second (Y or latitude) coordinates. Any Z or M coordinate values are ignored.
	 *
	 * <p>Coordinates are compared numerically, so that 0.0 and -0.0 are considered equal. Two empty positions are
	 * considered equal.</p>
	 *
	 * @param p0 a {@code Position}
	 * @param p1 another {@code Position}
	 * @return true if both positions have the same X and Y coordinate values
	 */
	public static boolean equals2D(Position p0, Position p1) {
		if (p0.isEmpty() || p1.isEmpty()) {
			// two empty positions are equal; an empty position never equals a non-empty one
			return p0.isEmpty() && p1.isEmpty();
		}
		return p0.getCoordinate(0) == p1.getCoordinate(0) && p0.getCoordinate(1) == p1.getCoordinate(1);
	}

	public static <P extends Position> PositionSequence<P> collect(Class<P> positionType, P... positions) {
		PositionSequenceBuilder<P> builder = PositionSequenceBuilders.fixedSized(positions.length, positionType);
		for(P p : positions) {
			builder.add(p);
		}
		return builder.toPositionSequence();
	}

	@SuppressWarnings("unchecked")
	public static <P extends Position> PositionFactory<P> getFactoryFor(Class<P> pClass) {
        // PositionType pairs each class token with a factory for precisely that class.
        return (PositionFactory<P>) PositionType.forClass(pClass).getFactory();
	}

	/**
	 * Copies the source positions to a new PositionSequence.
	 *
	 * <P>Copies within the same horizontal coordinate family retain the axis units of the source.
	 * If the target position class has a larger coordinate
	 * dimensions then the source, the specified defaultValue is used for the missing coordinate values.</p>
	 *
	 * @param targetPosClass target type of {@code Position}
	 * @param defaultValue default coordinate value
	 * @return a copy of the source positions
	 */
	public static <Q extends Position, P extends Position> PositionSequence<P> copy(
			final PositionSequence<Q> source,
			final Class<P> targetPosClass,
			double defaultValue) {
		PositionFactory<P> factory = getFactoryFor(targetPosClass);
        var sourceFactory = source.getPositionFactory();
        if (sourceFactory != null) {
            var sourceUnits = CoordinateDomain.of(sourceFactory);
            var units = sameHorizontalAxes(source.getPositionClass(), targetPosClass)
                    ? sourceUnits : CoordinateDomain.of(factory);
            factory = inUnits(factory, units.withOptionalUnits(
                    factory.hasZComponent() ? sourceUnits.zUnit() : Unit.METER,
                    factory.hasMComponent() ? sourceUnits.mUnit() : Unit.METER));
        }
        return copy(source, factory, defaultValue);
    }

    private static boolean sameHorizontalAxes(Class<?> first, Class<?> second) {
        return (G2D.class.isAssignableFrom(first) && G2D.class.isAssignableFrom(second))
                || (C2D.class.isAssignableFrom(first) && C2D.class.isAssignableFrom(second));
    }

    static <Q extends Position, P extends Position> PositionSequence<P> copy(
            PositionSequence<Q> source, PositionFactory<P> factory, double defaultValue) {
        PositionSequenceBuilder<P> builder = new FixedSizePositionSequenceBuilder<>(source.size(), factory);
        if (source.isEmpty()) return builder.toPositionSequence();

        var sourceFactory = source.getPositionFactory();
        var sourceUnits = CoordinateDomain.of(sourceFactory);
        var targetUnits = CoordinateDomain.of(factory);
        if (sameHorizontalAxes(source.getPositionClass(), factory.forClass())) {
            targetUnits.requireSameHorizontalUnits(sourceUnits);
        }
        boolean copyZ = factory.hasZComponent() && sourceFactory.hasZComponent();
        boolean copyM = factory.hasMComponent() && sourceFactory.hasMComponent();
        if ((copyZ && !sourceUnits.zUnit().equals(targetUnits.zUnit()))
                || (copyM && !sourceUnits.mUnit().equals(targetUnits.mUnit()))) {
            throw new IllegalArgumentException("Incompatible units on a retained axis");
        }
        double[] target = new double[factory.getCoordinateDimension()];
        int sourceDimension = source.getCoordinateDimension();
        int horizontalCount = Math.min(2, Math.min(target.length, sourceDimension));
        int sourceZ = sourceDimension == 1 ? 0 : 2;
        int targetZ = target.length == 1 ? 0 : 2;
        Arrays.fill(target, defaultValue);
        source.accept((LLAPositionVisitor) coordinates -> {
            System.arraycopy(coordinates, 0, target, 0, horizontalCount);
            if (copyZ) target[targetZ] = coordinates[sourceZ];
            if (copyM) target[factory.getMComponentIndex()] = coordinates[sourceFactory.getMComponentIndex()];
            builder.add(target);
        });
        return builder.toPositionSequence();
    }

	/**
	 * Copies the source positions to a new PositionSequence.
	 *
	 * <P>Copies within the same horizontal coordinate family retain the axis units of the source.
	 * If the target position class has a larger coordinate
	 * dimensions then the source, Double.NaN is used for the missing coordinate values.</p>
	 *
	 * @param source the source PositionSequence
	 * @param targetPosClass target type of {@code Position}
	 * @param <P>
	 *
	 * @return a copy of the source positions
	 */
	public static <Q extends Position, P extends Position> PositionSequence<P> copy(
			final PositionSequence<Q> source,
			final Class<P> targetPosClass) {
		return copy(source, targetPosClass, Double.NaN);
	}
}
