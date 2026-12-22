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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Factories for creating Positions.
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 4/3/14
 */
public class Positions {

	public static Map<Class<?>, PositionFactory<?>> registeredFactoriesMap;

	static {
		registeredFactoriesMap = new HashMap<>();
		registeredFactoriesMap.put(G2D.class, new CanMakeG2D());
		registeredFactoriesMap.put(G2DM.class, new CanMakeG2DM());
		registeredFactoriesMap.put(G3D.class, new CanMakeG3D());
		registeredFactoriesMap.put(G3DM.class, new CanMakeG3DM());
		registeredFactoriesMap.put(C2D.class, new CanMakeP2D());
		registeredFactoriesMap.put(C2DM.class, new CanMakeP2DM());
		registeredFactoriesMap.put(C3D.class, new CanMakeP3D());
		registeredFactoriesMap.put(C3DM.class, new CanMakeP3DM());
	}

	/**
	 * Creates a position by class. Cartesian X and Y are in metres. Geographic longitude and latitude are in degrees
	 * and follow the ranges and normalization of {@link G2D}.
	 *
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

    static <P extends Position> PositionFactory<P> inUnits(PositionFactory<P> factory, CoordinateDomain units) {
        return units.equals(CoordinateDomain.of(factory)) ? factory : new UnitAwarePositionFactory<>(factory, units);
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
		PositionFactory<P> pf = (PositionFactory<P>)registeredFactoriesMap.get(pClass);
		if(pf != null) {
			return pf;
		}

		throw new UnsupportedOperationException(
				String.format(
						"Position type %s unsupported",
						pClass.getSimpleName()
				)
		);
	}

	/**
	 * Copies the source positions to a new PositionSequence.
	 *
	 * <P>Copies within the same horizontal coordinate family retain the axis units of the source.
	 * If the target position class has a larger coordinate
	 * dimensions then the source, the specified defaultValue is used for the missing coordinate values.</p>
	 *
	 * @param source
	 * @param targetPosClass target type of {@code Position}
	 * @param defaultValue default coordinate value
	 * @param <P>
	 *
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
	 * @param source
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

	//Factories
	public static class CanMakeP2D implements PositionFactory<C2D> {

		@Override
		public Class<C2D> forClass() {
			return C2D.class;
		}

		@Override
		public int getCoordinateDimension() {
			return 2;
		}

		@Override
		public C2D mkPosition(double... coordinates) {
			return (coordinates.length == 0 ? new C2D() : new C2D( coordinates[0], coordinates[1] ));
		}

		@Override
		public boolean hasZComponent() {
			return false;
		}

		@Override
		public boolean hasMComponent() {
			return false;
		}

		@Override
		public int getMComponentIndex() {
			return -1;
		}
	}

	public static class CanMakeP2DM implements PositionFactory<C2DM> {

		@Override
		public Class<C2DM> forClass() {
			return C2DM.class;
		}

		@Override
		public int getCoordinateDimension() {
			return 3;
		}

		@Override
		public C2DM mkPosition(double... coordinates) {
			return coordinates.length == 0 ? new C2DM() : new C2DM( coordinates[0], coordinates[1], coordinates[2] );
		}

		@Override
		public boolean hasZComponent() {
			return false;
		}

		@Override
		public boolean hasMComponent() {
			return true;
		}

		@Override
		public int getMComponentIndex() {
			return 2;
		}
	}

	public static class CanMakeP3D implements PositionFactory<C3D> {

		@Override
		public Class<C3D> forClass() {
			return C3D.class;
		}

		@Override
		public int getCoordinateDimension() {
			return 3;
		}

		@Override
		public C3D mkPosition(double... coordinates) {
            /*
             In some cases we do not have 3 coordinates here but
			 * only two. in this case we are using 0.0 as z coordinate.
			 */
			return coordinates.length == 0 ? new C3D() : new C3D(
					coordinates[0], coordinates[1],
					coordinates.length > 2 ? coordinates[2] : 0.0
			);
		}

		@Override
		public boolean hasZComponent() {
			return true;
		}

		@Override
		public boolean hasMComponent() {
			return false;
		}

		@Override
		public int getMComponentIndex() {
			return -1;
		}
	}

	public static class CanMakeP3DM implements PositionFactory<C3DM> {

		@Override
		public Class<C3DM> forClass() {
			return C3DM.class;
		}

		@Override
		public int getCoordinateDimension() {
			return 4;
		}

		@Override
		public C3DM mkPosition(double... coordinates) {
			return coordinates.length == 0 ? new C3DM() : new C3DM(
					coordinates[0], coordinates[1], coordinates[2],
					coordinates[3]
			);
		}

		@Override
		public boolean hasZComponent() {
			return true;
		}

		@Override
		public boolean hasMComponent() {
			return true;
		}

		@Override
		public int getMComponentIndex() {
			return 3;
		}
	}

	//Factories
	public static class CanMakeG2D implements PositionFactory<G2D> {

		@Override
		public Class<G2D> forClass() {
			return G2D.class;
		}

		@Override
		public int getCoordinateDimension() {
			return 2;
		}

		@Override
		public G2D mkPosition(double... coordinates) {
			return (coordinates.length == 0 ? new G2D() : new G2D( coordinates[0], coordinates[1] ));
		}

		@Override
		public boolean hasZComponent() {
			return false;
		}

		@Override
		public boolean hasMComponent() {
			return false;
		}

		@Override
		public int getMComponentIndex() {
			return -1;
		}
	}

	public static class CanMakeG2DM implements PositionFactory<G2DM> {

		@Override
		public Class<G2DM> forClass() {
			return G2DM.class;
		}

		@Override
		public int getCoordinateDimension() {
			return 3;
		}

		@Override
		public G2DM mkPosition(double... coordinates) {
			return coordinates.length == 0 ? new G2DM() : new G2DM( coordinates[0], coordinates[1], coordinates[2] );
		}

		@Override
		public boolean hasZComponent() {
			return false;
		}

		@Override
		public boolean hasMComponent() {
			return true;
		}

		@Override
		public int getMComponentIndex() {
			return 2;
		}
	}

	public static class CanMakeG3D implements PositionFactory<G3D> {

		@Override
		public Class<G3D> forClass() {
			return G3D.class;
		}

		@Override
		public int getCoordinateDimension() {
			return 3;
		}

		@Override
		public G3D mkPosition(double... coordinates) {
			return coordinates.length == 0 ? new G3D() : new G3D( coordinates[0], coordinates[1], coordinates[2] );
		}

		@Override
		public boolean hasZComponent() {
			return true;
		}

		@Override
		public boolean hasMComponent() {
			return false;
		}

		@Override
		public int getMComponentIndex() {
			return -1;
		}
	}

	public static class CanMakeG3DM implements PositionFactory<G3DM> {

		@Override
		public Class<G3DM> forClass() {
			return G3DM.class;
		}

		@Override
		public int getCoordinateDimension() {
			return 4;
		}

		@Override
		public G3DM mkPosition(double... coordinates) {
			return coordinates.length == 0 ? new G3DM() : new G3DM(
					coordinates[0], coordinates[1], coordinates[2],
					coordinates[3]
			);
		}

		@Override
		public boolean hasZComponent() {
			return true;
		}

		@Override
		public boolean hasMComponent() {
			return true;
		}

		@Override
		public int getMComponentIndex() {
			return 3;
		}
	}

}
