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

/**
 * Receives synchronous callbacks during a depth-first traversal of a geometry.
 * Points, line strings and polygons each receive one callback, even when empty.
 * For a collection (including a multi-geometry), traversal calls
 * {@link #visit(AbstractGeometryCollection)}, visits each component in iteration
 * order with the same visitor, then calls {@link #endVisit(AbstractGeometryCollection)}.
 * An empty collection receives the two collection callbacks consecutively.
 *
 * <p>If a callback throws, the exception propagates from {@code accept} and traversal
 * stops. Collections still being traversed receive no further callbacks.
 *
 * @param <P> the position type of the geometries being visited
 *
 * @see org.geolatte.geom.Geometry#accept(GeometryVisitor)
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 4/22/11
 */
public interface GeometryVisitor<P extends Position> {

    /**
     * Visits a point.
     * @param point the point being visited
     */
    public void visit(Point<P> point);

    /**
     * Visits a line string. A {@link LinearRing} visited directly also uses this callback.
     *
     * @param lineString the line string being visited
     */
    public void  visit(LineString<P> lineString);

    /**
     * Visits a polygon once, including when it is empty. A visitor that needs the
     * boundary rings can iterate over the polygon here, in exterior-then-interior order.
     * The rings receive no separate callbacks during polygon traversal.
     *
     * @param polygon the polygon being visited
     */
    public void visit(Polygon<P> polygon);

    /**
     * Enters a collection before its first component. Traversal visits the components automatically.
     *
     * @param <G> the component geometry type
     * @param collection the collection being entered
     */
    public <G extends Geometry<P>> void visit(AbstractGeometryCollection<P,G> collection);

    /**
     * Leaves a collection after all its components have been visited successfully.
     * The default implementation does nothing.
     *
     * @param <G> the component geometry type
     * @param collection the same collection passed to the corresponding entry callback
     */
    default public <G extends Geometry<P>> void endVisit(AbstractGeometryCollection<P,G> collection) {
    }

}
