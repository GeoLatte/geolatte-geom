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

package org.geolatte.geom;

import java.util.Arrays;

/**
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 4/25/11
 */
abstract class AbstractPositionSequenceBuilder<P extends Position> implements PositionSequenceBuilder<P> {

    protected final PositionFactory<P> factory;
    protected final double[] coords;
    private final CoordinateDomain domain;
    private int numAdded = 0;

    public AbstractPositionSequenceBuilder(PositionFactory<P> factory) {
        if (factory == null) throw new IllegalArgumentException("Require a non-null Coordinate reference system.");
        this.factory = factory;
        this.domain = CoordinateDomain.of(factory);
        this.coords = new double[factory.getCoordinateDimension()];
    }

    @Override
    public PositionSequenceBuilder<P> add(double... coordinates) {
        if (coordinates.length < this.factory.getCoordinateDimension())
            throw new IllegalArgumentException(String.format("Parameter must be array of length %d", factory.getCoordinateDimension()));
        int dimension = factory.getCoordinateDimension();
        double first = dimension >= 2 ? domain.normalizeX(coordinates[0], coordinates[1]) : coordinates[0];
        addCoordinate(first);
        for (int i = 1; i < dimension; i++) {
            addCoordinate(coordinates[i]);
        }
        numAdded++;
        return this;
    }

    @Override
    public PositionSequenceBuilder<P> add(P pos) {
        if (pos.isEmpty()) {
            throw new IllegalArgumentException("Cannot add an empty position to a position sequence");
        }
        // A builder for a base class can receive a position with extra axes.
        var retainedUnits = pos.domain.withOptionalUnits(
                factory.hasZComponent() ? pos.domain.zUnit() : domain.zUnit(),
                factory.hasMComponent() ? pos.domain.mUnit() : domain.mUnit());
        domain.requireSameUnits(retainedUnits);
        if (pos.getCoordinateDimension() < coords.length) Arrays.fill(coords, 0);
        return add(pos.toArray(coords));
    }

    @Override
    public int getNumAdded() {
        return numAdded;
    }

    protected abstract void addCoordinate(double val);
}
