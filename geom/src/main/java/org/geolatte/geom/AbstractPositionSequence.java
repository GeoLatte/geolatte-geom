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

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.Iterator;

/**
 * @author Karel Maesen, Geovise BVBA, 2011
 */
abstract class AbstractPositionSequence<P extends Position> implements PositionSequence<P>, Serializable {

    @Serial
    private static final long serialVersionUID = 6884205871950410216L;

    private final PositionFactory<P> factory;

    public AbstractPositionSequence(PositionFactory<P> factory) {
        this.factory = factory;
    }

    public Class<P> getPositionClass() {
        return factory.forClass();
    }

    @Override
    public PositionFactory<P> getPositionFactory() {
        return factory;
    }

    @Override
    public P getPositionN(int index) {
        double[] co = new double[getCoordinateDimension()];
        getCoordinates(index, co);
        return factory.mkPosition(co);
    }

    @Override
    public int getCoordinateDimension() {
        return this.factory.getCoordinateDimension();
    }

    @Override
    public final boolean equals(Object obj) {
        if (this == obj) return true;
        if (!(obj instanceof AbstractPositionSequence<?> other) || size() != other.size()) return false;
        if (factory == null || other.factory == null) return factory == other.factory;
        if (getPositionClass() != other.getPositionClass()) return false;
        if (isEmpty()) return true;
        if (!CoordinateDomain.of(factory).equals(CoordinateDomain.of(other.factory))) return false;

        var left = new CoordinateCursor(this);
        var right = new CoordinateCursor(other);
        for (int i = 0; i < size(); i++) {
            if (!Arrays.equals(left.next(), right.next())) return false;
        }
        return true;
    }

    @Override
    public final int hashCode() {
        int hash = 31 * coordinateHash() + (factory == null ? 0 : getPositionClass().hashCode());
        return isEmpty() ? hash : 31 * hash + CoordinateDomain.of(factory).hashCode();
    }

    int coordinateHash() {
        int hash = 1;
        if (!isEmpty()) {
            var cursor = new CoordinateCursor(this);
            for (int i = 0; i < size(); i++) {
                for (double coordinate : cursor.next()) {
                    hash = 31 * hash + Double.hashCode(coordinate);
                }
            }
        }
        return hash;
    }

    /** Reads each leaf in order, reusing one coordinate buffer across child boundaries. */
    static final class CoordinateCursor {
        private final Deque<Iterator<? extends PositionSequence<?>>> parents = new ArrayDeque<>();
        private final double[] coordinates;
        private PositionSequence<?> current;
        private int index;

        CoordinateCursor(PositionSequence<?> sequence) {
            current = sequence;
            coordinates = new double[sequence.getCoordinateDimension()];
        }

        double[] next() {
            while (current instanceof NestedPositionSequence<?> || index == current.size()) {
                if (current instanceof NestedPositionSequence<?> nested) {
                    parents.push(Arrays.asList(nested.children).iterator());
                }
                // The caller knows from the total size that another position exists.
                while (!parents.peek().hasNext()) parents.pop();
                current = parents.peek().next();
                index = 0;
            }
            current.getCoordinates(index++, coordinates);
            return coordinates;
        }
    }

    @Override
    public abstract PositionSequence<P> clone();

    @Override
    abstract public void accept(PositionVisitor<P> visitor);

}
