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

import java.util.List;
import java.util.Objects;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * A <code>PositionSequence</code> is an ordered sequence of <code>Position</code>s.
 *
 * <p>A <code>PositionSequence</code> is typically used to store the <code>Position</code>s (vertices) that define a
 * curve (a 1-dimensional geometric primitive), with the subtype of the curve specifying the form of interpolation between
 * consecutive <code>Position</code>s. (E.g.a <code>LineString</code> uses linear interpolation between <code>Position</code>s.)</p>
 *
 * <p>Raw coordinate access, iteration and {@link #getPositionN} use the units of
 * the builder or factory that created this sequence. Geographic longitudes are
 * normalized in those units as specified by {@link G2D}.</p>
 *
 * <p>The built-in packed and nested sequences compare by position class and ordered coordinates.
 * Non-empty sequences also compare units on all corresponding axes. Child boundaries have no effect on equality or hashing. Coordinates follow
 * {@link Double#compare(double, double)} semantics, including for NaN and signed zero.</p>
 *
 * @author Karel Maesen, Geovise BVBA, 2011
 */
public interface PositionSequence<P extends Position> extends Iterable<P> {

    PositionSequence<P> clone();

    Class<P> getPositionClass();

    PositionFactory<P> getPositionFactory();

    /**
     * Returns true iff this <code>PositionSequence</code> contains no <code>Position</code>s
     *
     * @return true iff this <code>PositionSequence</code> contains no <code>Position</code>s
     */
    boolean isEmpty();

    /**
     * Returns the coordinate dimension of this <code>PositionSequence</code>.
     *
     * <p>The coordinate dimension is number of measurements or axes needed to describe <code>Position</code>
     * in the coordinate system associated with this <code>PositionSequence</code>.</p>
     *
     * @return the coordinate dimension of this <code>PositionSequence</code>
     */
    int getCoordinateDimension();

    /**
     * Returns the number of <code>Position</code>s contained in this <code>PositionSequence</code>.
     *
     * @return the number of <code>Position</code>s contained in this <code>PositionSequence</code>.
     */
    int size();

    /**
     * Copies the coordinates at position i into the specified array.
     *
     * @param position    the position index to copy
     * @param coordinates the destination array
     * @throws IllegalArgumentException if the destination array is smaller than the coordiante dimension.
     */
    void getCoordinates(int position, double[] coordinates);

    /**
     * Returns one coordinate of the position at the specified index, without creating the position.
     *
     * @param position the index of the position
     * @param index    the index of the coordinate, from 0 to the coordinate dimension - 1 (as for
     *                 {@link Position#getCoordinate(int)})
     * @return the coordinate
     * @throws IndexOutOfBoundsException if the position or the coordinate index is out of range
     */
    default double getCoordinate(int position, int index) {
        if (index < 0 || index >= getCoordinateDimension()) {
            throw new IndexOutOfBoundsException("Coordinate index " + index + " for dimension " + getCoordinateDimension());
        }
        double[] coordinates = new double[getCoordinateDimension()];
        getCoordinates(position, coordinates);
        return coordinates[index];
    }

    P getPositionN(int index);

    default P first() {
        return getPositionN(0);
    }

    default P last() {
        return getPositionN(size() - 1);
    }

    /**
     * Accepts a <code>PositionVisitor</code>.
     *
     * <p>This instance will pass the visitor to all of its <code>Position</code>s.</p>
     *
     * @param visitor the visitor for this instance's <code>Position</code>s
     */
    void accept(PositionVisitor<P> visitor);

    /**
     * Calls {@code action} synchronously for each position in increasing index order.
     * An empty sequence makes no calls. If the action throws, traversal stops and
     * the exception propagates to the caller.
     *
     * <p>Each array has length {@link #getCoordinateDimension()} and contains the
     * same ordinates as {@link #getCoordinates(int, double[])} for that index, in
     * normalized axis order and native units. The action must treat the array as
     * read-only. Its contents are valid only during the call because the sequence
     * may reuse the array. To retain a tuple, copy it inside the action, for example
     * {@code sequence.forEachCoordinates(tuple -> saved.add(tuple.clone()))}.
     *
     * @param action the operation to perform on each position's coordinates
     * @throws NullPointerException if the action is null, including for an empty sequence
     */
    default void forEachCoordinates(Consumer<? super double[]> action) {
        Objects.requireNonNull(action, "action");
        int count = size();
        if (count == 0) return;
        double[] coordinates = new double[getCoordinateDimension()];
        for (int i = 0; i < count; i++) {
            getCoordinates(i, coordinates);
            action.accept(coordinates);
        }
    }

    /**
     * Creates a new <code>PositionSequence</code> with positions in reverse order.
     *
     * @return a PositionSequence with the positions of this instance in reverse order.
     */
    PositionSequence<P> reverse();

    default Stream<P> stream() {
        return StreamSupport.stream(this.spliterator(), false);
    }

    default List<P> toList() {
        return this.stream().collect(Collectors.toList());
    }

    default Spliterator<P> splitIterator() {
        return Spliterators.spliteratorUnknownSize(this.iterator(), Spliterator.ORDERED | Spliterator.IMMUTABLE);
    }
}
