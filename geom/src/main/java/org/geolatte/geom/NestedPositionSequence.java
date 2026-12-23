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
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * @author Karel Maesen, Geovise BVBA, 2011
 */
class NestedPositionSequence<P extends Position> extends AbstractPositionSequence<P> {

    @Serial
    private static final long serialVersionUID = 284517647682708148L;

    protected final PositionSequence<P>[] children;
    private final int size;


    NestedPositionSequence(PositionSequence<P>[] children) {
        super(extractFactory(children));
        this.children = children.clone();
        for (int i = 0; i < this.children.length; i++) {
            var child = this.children[i];
            if (!(child instanceof AbstractPositionSequence<?>)) {
                this.children[i] = PackedPositionSequence.copyOf(child, child.getPositionFactory());
            }
        }
        this.size = calculateSize();
    }

    private static <C extends Position> PositionFactory<C> extractFactory(PositionSequence<C>[] children) {
        if (children == null) {
            throw new IllegalArgumentException("Null or empty children array not allowed.");
        } else {
            PositionFactory<C> factory = null;
            for (PositionSequence<C> seq : children) {
                if (seq == null) {
                    throw new IllegalArgumentException("No null entries allowed in children array.");
                }
                if (seq.isEmpty()) continue;
                if (factory != null && !factory.equals(seq.getPositionFactory())) {
                    throw new IllegalArgumentException("All child sequences must have the same Coordinate Reference System");
                }
                factory = seq.getPositionFactory();
            }
            if (factory == null && children.length > 0) {
                // all children are empty: take the factory of the first child, so that the coordinate dimension
                // and position class remain known
                factory = children[0].getPositionFactory();
            }
            return factory;
        }
    }

    private int calculateSize() {
        int size = 0;
        for (PositionSequence<P> child : children) {
            size += child.size();
        }
        return size;

    }

    public PositionSequence<P>[] getChildren() {
        return Arrays.copyOf(this.children, this.children.length);
    }

    /**
     * Tests whether this sequence contains no positions.
     *
     * <p>A nested sequence whose children are all empty is itself empty, so that a geometry collection
     * whose elements are all empty corresponds to the empty set (ISO/IEC 13249-3, ST_IsEmpty).</p>
     *
     * @return true if this sequence contains no positions
     */
    @Override
    public boolean isEmpty() {
        return this.size == 0;
    }

    @Override
    public int size() {
        return this.size;
    }

    @Override
    public NestedPositionSequence<P> clone() {
        return this; //this is correct since this object is immutable.
    }

    @Override
    public double getCoordinate(int position, int index) {
        int childOffset = position;
        for (PositionSequence<P> child : children) {
            if (childOffset >= 0 && childOffset < child.size()) {
                return child.getCoordinate(childOffset, index);
            }
            childOffset -= child.size();
        }
        throw new IndexOutOfBoundsException(String.format("Index %d not found in collection of size %d", position, size()));
    }

    @Override
    public void getCoordinates(int position, double[] coordinates) {
        int childOffset = position;
        for (PositionSequence<P> child : children) {
            if (childOffset < child.size()) {
                child.getCoordinates(childOffset, coordinates);
                return;
            } else {
                childOffset -= child.size();
            }
        }
        throw new ArrayIndexOutOfBoundsException(String.format("Index %d not found in collection of size %d", position, size()));

    }



    @Override
    public void accept(PositionVisitor<P> visitor) {
        for (PositionSequence<P> child : children) {
            child.accept(visitor);
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Traversal visits each child's positions in order before moving to the
     * next sibling. Empty children contribute no positions. This implementation
     * shares one coordinate array across all children of a single traversal.
     */
    @Override
    public void forEachCoordinates(Consumer<? super double[]> action) {
        Objects.requireNonNull(action, "action");
        if (isEmpty()) return;
        double[] tuple = new double[getCoordinateDimension()];
        var parents = new ArrayDeque<Iterator<PositionSequence<P>>>();
        var childrenIterator = Arrays.asList(children).iterator();
        while (true) {
            if (!childrenIterator.hasNext()) {
                if (parents.isEmpty()) return;
                childrenIterator = parents.pop();
                continue;
            }
            var child = childrenIterator.next();
            if (child instanceof NestedPositionSequence<P> nested) {
                parents.push(childrenIterator);
                childrenIterator = Arrays.asList(nested.children).iterator();
            } else {
                int count = child.size();
                for (int i = 0; i < count; i++) {
                    child.getCoordinates(i, tuple);
                    action.accept(tuple);
                }
            }
        }
    }

    /**
     * Creates a new <code>PositionSequence</code> with positions in reverse order.
     *
	 */
    @Override
    public PositionSequence<P> reverse() {
        PositionSequence<P>[] childrenCopy =  this.getChildren();
        for (int i = 0; i < childrenCopy.length; i++){
            childrenCopy[i] = childrenCopy[i].reverse();
        }
        reverseInPlace(childrenCopy);
        return new NestedPositionSequence<>( childrenCopy );
    }

    private void reverseInPlace(PositionSequence<P>[] arr ) {
        for (int i = 0; i < arr.length/2; i++) {
            PositionSequence<P> h = arr[i];
            arr[i] = arr[arr.length - 1 -i];
            arr[arr.length - 1 -i] = h;
        }
    }

    @Override
    public String toString() {
        StringBuilder builder = new StringBuilder();
        builder.append("[");
        for (int i = 0; i < children.length; i++) {
            if (i > 0) builder.append(",");
            builder.append(children[i]);
        }
        builder.append("]");
        return builder.toString();
    }

    @Override
    public Iterator<P> iterator() {

        return new Iterator<>() {
            private int childIndex = 0;
            private Iterator<P> currentChildIterator = Collections.emptyIterator();

            @Override
            public boolean hasNext() {
                while (!currentChildIterator.hasNext()) {
                    if (childIndex == children.length) return false;
                    currentChildIterator = children[childIndex++].iterator();
                }
                return true;
            }

            @Override
            public P next() {
                if (!hasNext()) throw new NoSuchElementException();
                return currentChildIterator.next();
            }

            @Override
            public void remove() {
                throw new UnsupportedOperationException("Remove not supported on PointSets.");
            }
        };
    }

}
