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

import java.io.Serial;
import java.io.Serializable;
import java.util.Objects;

/**
 * An axis of a <code>CoordinateSystem.</code>
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 4/29/11
 */
abstract public class CoordinateSystemAxis implements Serializable {

    @Serial
    private static final long serialVersionUID = 6884205871950410216L;

    private final String axisName;
    private final CoordinateSystemAxisDirection coordinateSystemAxisDirection;
    private final Unit unit;
    private final int normalOrder;

    /**
     * Creates an instance
     *
     * @param axisName                      the name for this axis
     * @param coordinateSystemAxisDirection the direction for this axis
     * @param unit                          the unit of this axis
     */
    CoordinateSystemAxis(String axisName, CoordinateSystemAxisDirection coordinateSystemAxisDirection, Unit unit) {
        this.axisName = axisName;
        this.coordinateSystemAxisDirection = coordinateSystemAxisDirection;
        this.unit = unit;
        this.normalOrder = coordinateSystemAxisDirection.getDefaultNormalOrder();
    }

    /**
     * Creates an instance with
     *
     * @param axisName                      the name for this axis
     * @param coordinateSystemAxisDirection the direction for this axis
     * @param unit                          the unit of this axis
     */
    CoordinateSystemAxis(String axisName, CoordinateSystemAxisDirection coordinateSystemAxisDirection, int normalOrder, Unit unit) {
        this.axisName = axisName;
        this.coordinateSystemAxisDirection = coordinateSystemAxisDirection;
        this.unit = unit;
        this.normalOrder = normalOrder;
    }


    /**
     * Returns the name of this axis.
     *
     * @return the Axis name
     */
    public String getAxisName() {
        return axisName;
    }

    public CoordinateSystemAxisDirection getAxisDirection() {
        return coordinateSystemAxisDirection;
    }

    public Unit getUnit() {
        return unit;
    }

    /**
     * Returns the sort key for this axis in normalized tuple order.
     *
     * <p>The coordinates of {@code Position}s in a specific {@code CoordinateSystem} needs to respect this invariant:
     * if the axes are sorted according to their normalOrder property, then this gives the order in which the corresponding
     * coordinate elements are stored in the position. Use
     * {@link CoordinateSystem#getComponentIndex(CoordinateSystemAxis)} to resolve the stored index.</p>
     */
    public int getNormalOrder() {
        return normalOrder;
    }

    /** Identifies the same tuple component, allowing a different axis name. */
    final boolean matchesComponent(CoordinateSystemAxis axis) {
        return axis != null && getClass() == axis.getClass()
                && coordinateSystemAxisDirection == axis.coordinateSystemAxisDirection
                && normalOrder == axis.normalOrder && Objects.equals(unit, axis.unit);
    }

    /** Axis definitions also compare their names. */
    @Override
    public boolean equals(Object o) {
        return this == o || o instanceof CoordinateSystemAxis axis
                && matchesComponent(axis) && Objects.equals(axisName, axis.axisName);
    }

    @Override
    public int hashCode() {
        int result = getClass().hashCode();
        result = 31 * result + Objects.hashCode(axisName);
        result = 31 * result + Objects.hashCode(coordinateSystemAxisDirection);
        result = 31 * result + Objects.hashCode(unit);
        return 31 * result + normalOrder;
    }

    @Override
    public String toString() {
        return "CoordinateSystemAxis{" +
                "axisName='" + axisName + '\'' +
                ", coordinateSystemAxisDirection=" + coordinateSystemAxisDirection +
                ", unit=" + unit +
                '}';
    }
}
