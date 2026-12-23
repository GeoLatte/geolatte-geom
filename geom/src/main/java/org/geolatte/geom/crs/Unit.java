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

/**
 * Unit of measurement for a {@link CoordinateSystemAxis}.
 *
 * @see Units
 */
public abstract class Unit extends CrsIdentifiable {

    @Serial
    private static final long serialVersionUID = -3170081983071163425L;

    /** Multiplier from this unit to its fundamental unit. */
    private final double conversionFactor;

    /**
     * Creates a named unit with the given conversion factor.
     *
     * @param crsId the unit identifier
     * @param name the unit name
     * @param conversionFactor multiplier from this unit to its fundamental unit
     */
    public Unit(CrsId crsId, String name, double conversionFactor) {
        super(crsId, name);
        this.conversionFactor = conversionFactor;
    }

    /**
     * {@return the multiplier that converts angular values to radians or linear values to metres}
     */
    public double getConversionFactor() {
        return conversionFactor;
    }

    /**
     * {@return true if this unit measures angles}
     */
    public abstract boolean isAngular();

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof Unit unit && super.equals(unit)
                && Double.compare(conversionFactor, unit.conversionFactor) == 0;
    }

    @Override
    public int hashCode() {
        return 31 * super.hashCode() + Double.hashCode(conversionFactor);
    }

    @Override
    public String toString() {
        return "Unit{" +
                "SRID=" + getCrsId() +
                ", conversionFactor=" + conversionFactor +
                '}';
    }
}
