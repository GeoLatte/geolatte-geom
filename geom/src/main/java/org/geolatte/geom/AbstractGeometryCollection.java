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

import org.geolatte.geom.crs.CoordinateReferenceSystem;

import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

/**
 * A <code>Geometry</code> that is an ordered collection of some number of <code>Geometry</code>s.
 *
 * <p>All elements, including empty geometries, must be in the same <code>CoordinateReferenceSystem</code>,
 * which is also the <code>CoordinateReferenceSystem</code> for the <code>GeometryCollection</code>.</p>
 *
 * @author Karel Maesen, Geovise BVBA, 2011
 */
abstract public class AbstractGeometryCollection<P extends Position, G extends Geometry<P>> extends Geometry<P> implements Complex<P,G> {

    private final List<G> geometries;

    /**
     * Constructs a <code>GeometryCollection</code> from the specified <code>Geometry</code>s.
     *
     * @param geometries the <code>Geometry</code>s that are the elements of the constructed <code>GeometryCollection</code>.
     * @throws IllegalArgumentException if no members are supplied. Use the CRS constructor for an empty collection.
     */
    @SafeVarargs
    public AbstractGeometryCollection(G... geometries) {
        this(geometries == null ? null : Arrays.asList(geometries));
    }

    /**
     * Constructs a <code>GeometryCollection</code> from the specified <code>Geometry</code>s, in the order of the list.
     *
     * @param geometries the <code>Geometry</code>s that are the elements of the constructed <code>GeometryCollection</code>.
     * @throws IllegalArgumentException if no members are supplied. Use the CRS constructor for an empty collection.
     * @throws IllegalStateException if a member is null or the members have different coordinate reference systems
     */
    public AbstractGeometryCollection(List<? extends G> geometries) {
        super(nestPositionSequences(checked(geometries)), getCrs(geometries));
        this.geometries = List.copyOf(geometries);
    }

    /**
     * Constructs an empty <code>GeometryCollection</code>
     *
     */
    public AbstractGeometryCollection(CoordinateReferenceSystem<P> crs) {
        super(crs);
        this.geometries = List.of();
    }


    /**
     * Returns the number of elements in this <code>GeometryCollection</code>.
     *
     * @return the number of elements of this instance.
     */
    public int getNumGeometries() {
        return geometries.size();
    }

    @Override
    @SuppressWarnings("rawtypes") // Geometry.class carries no position type at runtime.
    public Class<? extends Geometry> getComponentType() {
        return Geometry.class;
    }

    /**
     * Returns the elements of this collection in order.
     *
     * @return an unmodifiable list of the elements
     */
    @Override
    public List<G> components() {
        return this.geometries;
    }

    /**
     * Returns the <code>Geometry</code> element at the specified (zero-based) position in this <code>GeometryCollection</code>.
     *
     * @param num the position in the collection of the requested <code>Geometry</code>
     * @return the element <code>Geometry</code> at the position specified by the num parameter.
     */
    public G getGeometryN(int num) {
        if (num < 0 || num >= geometries.size()) {
            throw new IndexOutOfBoundsException(String.format(
                    "Index %d out of bounds for a collection with %d elements", num, geometries.size()));
        }
        return geometries.get(num);
    }

    @Override
    public int getDimension() {
        int maxDim = -1; // dimension of the empty set
        for (Geometry<?> part : this) {
            maxDim = Math.max(maxDim, part.getDimension());
        }
        return maxDim;
    }

    @Override
    public GeometryType getGeometryType() {
        return GeometryType.GEOMETRYCOLLECTION;
    }

    /**
     * Creates an <code>Iterator</code> over the elements of this <code>GeometryCollection</code>.
     *
     * @return an <code>Iterator</code> over the elements of this <code>GeometryCollection</code>.
     */
    public Iterator<G> iterator() {
        return geometries.iterator();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void accept(GeometryVisitor<P> visitor) {
        visitor.visit(this);
        for (G part : this) {
            part.accept(visitor);
        }
        visitor.endVisit(this);
    }

    // Runs before the positions of the members are read, so that a null member is reported as such.
    private static <P extends Position, G extends Geometry<P>> List<G> checked(List<G> geometries) {
        if (geometries == null) return null;
        String msg = "NULL element not allowed in Geometry array";
        CoordinateReferenceSystem<P> crs = null;
        for (Geometry<P> geometry : geometries) {
            if (geometry == null) throw new IllegalStateException(msg);
            if (crs == null) {
                crs = geometry.getCoordinateReferenceSystem();
            } else if (!crs.equals(geometry.getCoordinateReferenceSystem())) {
                throw new IllegalStateException("All collection members must share the same coordinate reference system.");
            }
        }
        return geometries;
    }

}
