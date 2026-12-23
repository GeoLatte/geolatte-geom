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

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A coordinate system.
 *
 * <p>A coordinate system is characterized by its {@link CoordinateSystemAxis CoordinateSystemAxes} (in order).</p>
 *
 * @param <P> the Position type for the system
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 4/29/11
 */
abstract public class CoordinateSystem<P extends Position> implements Serializable {

    private static final long serialVersionUID = 6884205871950410216L;

    private final CoordinateSystemAxis[] axes;

    /**
     * Constructs a <code>CoordinateSystem</code>.
     *
     * <p><code>CoordinateSystem</code>s are characterized by their {@link CoordinateSystemAxis CoordinateSystemAxes}. </p>
     *
     * @param axes the sequence (at least two) of its <code>CoordinateSystem</code>s.
     * @throws IllegalArgumentException when less than two axes are specified, or when an argument is null.
     */
    public CoordinateSystem(CoordinateSystemAxis... axes) {
        if (axes == null || axes.length == 0) {
            throw new IllegalArgumentException("Requires at least 1 axis");
        }
        for (CoordinateSystemAxis axis : axes) {
            if (axis == null) throw new IllegalArgumentException("Null axes are not allowed");
        }
        this.axes = axes.clone();
    }

    abstract public Class<P> getPositionClass();

    /**
     * Returns the {@link CoordinateSystemAxis CoordinateSystemAxes} of this <code>CoordinateSystem</code> (in order).
     *
     * @return
     */
    public CoordinateSystemAxis[] getAxes() {
        return Arrays.copyOf(axes, axes.length);
    }

    /**
     * Returns a list of all the directions of this systems
     *
     * @return a List of Coordinate system axis directions.
     */
    public List<CoordinateSystemAxisDirection> getAxisDirections(){
        List<CoordinateSystemAxisDirection> directions = new ArrayList<CoordinateSystemAxisDirection>(axes.length);
        for (CoordinateSystemAxis a: axes){
            directions.add(a.getAxisDirection());
        }
        return directions;
    }

    /**
     * Returns the normal order value for the axes of this systems in the order that the axes have been defined for this
     * system.
     *
     * @return a List of Coordinate system axis directions.
     */
    public List<Integer> getAxisNormalOrder(){
        List<Integer> order = new ArrayList<Integer>(axes.length);
        for (CoordinateSystemAxis a: axes){
            order.add(a.getNormalOrder());
        }
        return order;
    }

    /**
     * Returns the coordinate dimension, i.e. the number of axes in this coordinate system.
     *
     * @return
     */
    public int getCoordinateDimension() {
        return this.axes.length;
    }

    /**
     * Looks up an axis by runtime class, direction, unit and normal order. Axis names may differ.
     *
     * @param axis the axis to look up
     * @return its index in declaration order, or -1 if absent
     * @see #getComponentIndex(CoordinateSystemAxis)
     */
    public int getAxisIndex(CoordinateSystemAxis axis) {
        int i = 0;
        for (CoordinateSystemAxis a : axes) {
            if (a.matchesComponent(axis)) return i;
            i++;
        }
        return -1;
    }

    /**
     * Returns the stored ordinate index for an axis in this system. Component order
     * is the declaration order sorted by each axis's normal order. For example, M
     * occupies component 2 in XYM and component 0 in a measure-only system.
     *
     * @param axis the axis to match as in {@link #getAxisIndex(CoordinateSystemAxis)}
     * @return the zero-based index for {@link Position#getCoordinate(int)}
     * @throws IllegalArgumentException if the axis does not belong to this system
     */
    public int getComponentIndex(CoordinateSystemAxis axis) {
        int declared = getAxisIndex(axis);
        if (declared < 0) throw new IllegalArgumentException("Axis does not belong to this coordinate system: " + axis);
        return componentIndex(declared);
    }

    private int componentIndex(int declared) {
        int order = axes[declared].getNormalOrder();
        int rank = 0;
        for (int i = 0; i < axes.length; i++) {
            int other = axes[i].getNormalOrder();
            if (other < order || (other == order && i < declared)) rank++;
        }
        return rank;
    }

    /**
     * @param i zero-based stored ordinate index
     * @return the axis at that index in normalized component order
     * @throws IndexOutOfBoundsException if the index is outside the position layout
     * @see #getComponentIndex(CoordinateSystemAxis)
     */
    public CoordinateSystemAxis getAxisForComponentIndex(int i) {
        java.util.Objects.checkIndex(i, axes.length);
        for (int declared = 0; declared < axes.length; declared++) {
            if (componentIndex(declared) == i) return axes[declared];
        }
        throw new AssertionError("Missing axis for component " + i);
    }

    /**
     * Returns the {@link CoordinateSystemAxis} at the specified position.
     *
     * @param index
     * @return
     */
    public CoordinateSystemAxis getAxis(int index) {
        return this.axes[index];
    }

    /**
     * Returns the <code>Unit</code> of the axis at the specified position.
     *
     * @param index
     * @return
     */
    public Unit getAxisUnit(int index) {
        return this.axes[index].getUnit();
    }


    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;

        CoordinateSystem that = (CoordinateSystem) o;

        if (!Arrays.equals(axes, that.axes)) return false;

        return true;
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(axes);
    }

    /**
     * Create a coordinate system that merges this instance with the specified system
     * @param coordinateSystem the system to merge with
     * @return a new {@code CoordinateSystem}
     * @throws java.lang.UnsupportedOperationException if no supported coordinate system can represent the merge
     */
    public abstract CoordinateSystem<?> merge(OneDimensionCoordinateSystem<?> coordinateSystem);

    /**
     * Create a new coordinate system with the axes of this system plus the specified axis
     * @param axis the additional axis
     * @return a new {@code CoordinateSystem}
     * @throws java.lang.UnsupportedOperationException if no supported coordinate system can contain the axes.
     */
    public abstract CoordinateSystem<?> extend(CoordinateSystemAxis axis);

    /**
     * Does the coordinate system have a Vertical or Z axis?
     * @return
     */
    public abstract boolean hasZ();

    /**
     * does the system have a Measure axis?
     * @return
     */
    public abstract boolean hasM();

}
