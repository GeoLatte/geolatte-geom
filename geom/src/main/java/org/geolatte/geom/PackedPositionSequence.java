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
import java.util.Arrays;
import java.util.Iterator;
import java.util.Objects;

/**
 * @author Karel Maesen, Geovise BVBA, 2011
 */
class PackedPositionSequence<P extends Position> extends AbstractPositionSequence<P> {

    private static final long serialVersionUID = -3107915550483462414L;

    private final double[] coordinates;


    PackedPositionSequence(PositionFactory<P> factory, double[] coordinates) {
        this(factory, coordinates == null ? new double[0] : coordinates.clone(), false);
    }

    // Builders transfer an owned buffer whose tuples have already been validated.
    static <P extends Position> PackedPositionSequence<P> fromBuilder(PositionFactory<P> factory, double[] owned) {
        return new PackedPositionSequence<>(factory, owned, true);
    }

    private PackedPositionSequence(PositionFactory<P> factory, double[] owned, boolean validated) {
        super(factory);
        this.coordinates = owned;
        int dimension = getCoordinateDimension();
        if (owned.length % dimension != 0) throw new IllegalArgumentException("Incomplete coordinate tuple");
        if (!validated && dimension >= 2) {
            var domain = CoordinateDomain.of(factory);
            for (int i = 0; i < owned.length; i += dimension) {
                owned[i] = domain.normalizeX(owned[i], owned[i + 1]);
            }
        }
    }

    /** Copy externally supplied coordinates through the validating builder. */
    static <P extends Position> PositionSequence<P> copyOf(PositionSequence<P> source, PositionFactory<P> factory) {
        int size = source.size();
        var builder = new FixedSizePositionSequenceBuilder<>(size, factory);
        double[] tuple = new double[factory.getCoordinateDimension()];
        for (int i = 0; i < size; i++) {
            source.getCoordinates(i, tuple);
            builder.add(tuple);
        }
        return builder.toPositionSequence();
    }

    @Serial
    private Object readResolve() {
        // Older serialized sequences may predate validation and longitude normalization.
        return new PackedPositionSequence<>(getPositionFactory(), coordinates);
    }

    @Override
    public boolean isEmpty() {
        return this.coordinates.length == 0;
    }

    @Override
    public void accept(PositionVisitor<P> visitor) {
        for (P p : this) {
            visitor.visit(p);
        }
    }

    @Override
    public void accept(LLAPositionVisitor visitor) {
        double[] buffer = new double[getCoordinateDimension()];
        for (int i = 0; i < size(); i++) {
            getCoordinates(i, buffer);
            visitor.visit(buffer);
        }
    }

    /**
     * Creates a new <code>PositionSequence</code> with positions in reverse order.
     *
     * @return
     */
    @Override
    public PositionSequence<P> reverse() {
        PositionSequenceBuilder<P> builder = new FixedSizePositionSequenceBuilder<>(size(), getPositionFactory());
        double[] coords = new double[getCoordinateDimension()];
        for (int i = size() - 1; i >= 0 ; i--) {
            getCoordinates(i, coords);
            builder.add(coords);
        }
        return builder.toPositionSequence();
    }

    @Override
    public P getPositionN(int index) {
        if (getPositionFactory() instanceof PositionType.Factory<P> factory) {
            Objects.checkIndex(index, size());
            return factory.read(coordinates, index * getCoordinateDimension());
        }
        return super.getPositionN(index);
    }

    @Override
    public int size() {
        return this.coordinates.length / getCoordinateDimension();
    }


    @Override
    public Iterator<P> iterator() {
        return new PositionSequenceIterator<P>(this);
    }

    @Override
    public PositionSequence<P> clone() {
        return fromBuilder(getPositionFactory(), coordinates.clone());
    }

    @Override
    public double getCoordinate(int position, int index) {
        int dim = getCoordinateDimension();
        if (index < 0 || index >= dim) {
            throw new IndexOutOfBoundsException("Coordinate index " + index + " for dimension " + dim);
        }
        if (position < 0 || position >= size()) {
            throw new IndexOutOfBoundsException("Position " + position + " in a sequence of size " + size());
        }
        return this.coordinates[position * dim + index];
    }

    @Override
    public void getCoordinates(int position, double[] coordinates) {
        int dim = getCoordinateDimension();
        if(coordinates.length < dim) {
            throw new IllegalArgumentException("Position argument must be an array of size at least " + dim);
        }
        for(int i = 0; i < dim; i++) {
            coordinates[i] = this.coordinates[position * dim + i];
        }
    }


    @Override
    int coordinateHash() {
        return Arrays.hashCode(coordinates);
    }

    @Override
    public String toString() {
        StringBuilder builder = new StringBuilder("[");
        for (int i = 0; i < size(); i++) {
            if (i > 0) builder.append(" ,");
            addCoordinate(i, builder);
        }
        builder.append("]");
        return builder.toString();
    }

    private void addCoordinate(int index, StringBuilder builder) {
        double[] c = new double[getCoordinateDimension()];
        this.getCoordinates(index, c);
        for (int i = 0; i < getCoordinateDimension(); i ++) {
            builder.append(c[i])
                    .append(" ");
        }
    }



}
