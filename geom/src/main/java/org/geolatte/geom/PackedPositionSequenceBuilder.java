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
final class PackedPositionSequenceBuilder<P extends Position> implements PositionSequenceBuilder<P> {

    private final PositionFactory<P> factory;
    private final double[] coords;
    private final CoordinateDomain domain;
    private final boolean fixedSize;
    private double[] buffer;
    private int used;

    PackedPositionSequenceBuilder(PositionFactory<P> factory, int capacity, boolean fixedSize) {
        if (factory == null) throw new IllegalArgumentException("Require a non-null position factory.");
        this.factory = factory;
        this.domain = CoordinateDomain.of(factory);
        this.coords = new double[factory.getCoordinateDimension()];
        this.buffer = new double[Math.multiplyExact(capacity, coords.length)];
        this.fixedSize = fixedSize;
    }

    @Override
    public PositionSequenceBuilder<P> add(double... coordinates) {
        if (coordinates.length < this.factory.getCoordinateDimension())
            throw new IllegalArgumentException(String.format("Parameter must be array of length %d", factory.getCoordinateDimension()));
        int dimension = factory.getCoordinateDimension();
        double first = dimension >= 2 ? domain.normalizeX(coordinates[0], coordinates[1]) : coordinates[0];
        int required = Math.addExact(used, dimension);
        if (required > buffer.length) {
            if (fixedSize) throw new IndexOutOfBoundsException("Builder is full");
            long grown = (long) buffer.length + buffer.length / 2;
            buffer = Arrays.copyOf(buffer, (int) Math.min(Integer.MAX_VALUE, Math.max(required, grown)));
        }
        buffer[used] = first;
        System.arraycopy(coordinates, 1, buffer, used + 1, dimension - 1);
        used = required;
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
        return used / coords.length;
    }

    @Override
    public PositionSequence<P> toPositionSequence() {
        if (fixedSize && used != buffer.length) {
            throw new IllegalStateException("Builder has not been filled to capacity");
        }
        // Appending to a full buffer requires a new array, so it is safe to share.
        return PackedPositionSequence.fromBuilder(factory, used == buffer.length ? buffer : Arrays.copyOf(buffer, used));
    }
}
