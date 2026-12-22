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
 * Copyright (C) 2010 - 2011 and Ownership of code is shared by:
 * Qmino bvba - Romeinsestraat 18 - 3001 Heverlee  (http://www.qmino.com)
 * Geovise bvba - Generaal Eisenhowerlei 9 - 2140 Antwerpen (http://www.geovise.com)
 */

package org.geolatte.geom.crs;

import org.geolatte.geom.Position;
import org.geolatte.geom.PositionFactory;
import org.geolatte.geom.Positions;

import java.io.Serial;

/**
 * A Coordinate Reference System.
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 8/2/11
 */
public abstract class CoordinateReferenceSystem<P extends Position> extends CrsIdentifiable {

    @Serial
    private static final long serialVersionUID = -7578540924668417470L;

    private final CoordinateSystem<P> coordinateSystem;
    private transient volatile CachedFactory<P> cachedFactory;

    // The class-level factory registry supports replacement after a CRS has been used.
    private record CachedFactory<P extends Position>(PositionFactory<P> registered, PositionFactory<P> bound) {}

    /**
     * Constructs a <code>CoordinateReferenceSystem</code>.
     *
     * @param crsId the {@link CrsId} that identifies this <code>CoordinateReferenceSystem</code> uniquely
     * @param name  the commonly used name for this <code>CoordinateReferenceSystem</code>
     * @param coordinateSystem the coordinate system to use
     * @throws IllegalArgumentException if less than two {@link CoordinateSystemAxis CoordinateSystemAxes} are passed.
     */
    public CoordinateReferenceSystem(CrsId crsId, String name, CoordinateSystem<P> coordinateSystem) {
        super(crsId, name);
        if (coordinateSystem == null)
            throw new IllegalArgumentException("No null arguments allowed");
        this.coordinateSystem = coordinateSystem;
    }


    /**
     * Returns the type token for the type of <code>Position</code>s referenced in this system.
     *
     * @return a Class object
     */
    public Class<P> getPositionClass() {
        return this.coordinateSystem.getPositionClass();
    }


    /** Returns the shared position factory for this CRS and its axis units. */
    public final PositionFactory<P> getPositionFactory() {
        var registered = Positions.getFactoryFor(getPositionClass());
        var cached = cachedFactory;
        if (cached != null && cached.registered() == registered) return cached.bound();
        synchronized (this) {
            cached = cachedFactory;
            if (cached == null || cached.registered() != registered) {
                cached = new CachedFactory<>(registered, registered.withUnitsOf(this));
                cachedFactory = cached;
            }
            return cached.bound();
        }
    }

    /**
     * Returns the <code>CoordinateSystem</code> associated with this <code>CoordinateReferenceSystem</code>.
     *
     * @return Returns the <code>CoordinateSystem</code> associated with this <code>CoordinateReferenceSystem</code>.
     */
    public CoordinateSystem<P> getCoordinateSystem() {
        return coordinateSystem;
    }

    /**
     * Returns the coordinate dimension, i.e. the number of axes in this coordinate reference system.
     *
     * @return the coordinate dimension
     */
    public int getCoordinateDimension() {
        return getCoordinateSystem().getCoordinateDimension();
    }

    /**
     * Return the {@link CoordinateSystemAxis CoordinateSystemAxes} associated with this <code>CoordinateReferenceSystem</code>.
     *
     * @return an array of {@link CoordinateSystemAxis CoordinateSystemAxes}.
     */
    public CoordinateSystemAxis getAxis(int idx) {
        return coordinateSystem.getAxis(idx);
    }

    /**
     * Returns the index of the specified axis in this {@code CoordinateReferenceSystem}, or
     * -1 if it is not an axis of this system.
     *
     * @param axis the axis to look up
     * @return the index of the specified axis in this {@code CoordinateReferenceSystem}
     */
    public int getAxisIndex(CoordinateSystemAxis axis) {
        return getCoordinateSystem().getAxisIndex(axis);
    }


    public boolean isCompound() {
        return false;
    }

    public <Q extends P> CoordinateReferenceSystem<Q> addVerticalSystem(LinearUnit unit, Class<Q> clazz){
        return CoordinateReferenceSystems.addVerticalSystem(this, clazz, unit);
    }

    public <Q extends P> CoordinateReferenceSystem<Q> addLinearSystem(LinearUnit unit, Class<Q> clazz){
        return CoordinateReferenceSystems.addLinearSystem(this, clazz, unit);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        if (!super.equals(o)) return false;

        CoordinateReferenceSystem that = (CoordinateReferenceSystem) o;

        if (!coordinateSystem.equals(that.coordinateSystem)) return false;

        return true;
    }

    @Override
    public int hashCode() {
        int result = super.hashCode();
        result = 31 * result + coordinateSystem.hashCode();
        return result;
    }

    public boolean hasZ() {
        return getCoordinateSystem().hasZ();
    }

    public boolean hasM() {
        return getCoordinateSystem().hasM();
    }

    public String toString() {
        return getName() + " (" + getCrsId().toString() + ")";
    }
}
