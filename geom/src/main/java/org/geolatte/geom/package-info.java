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

/**
 * An immutable geometry model based on OGC Simple Feature Access and SQL/MM Spatial.
 * A {@link org.geolatte.geom.Geometry Geometry} has a coordinate reference system (CRS) and an
 * ordered {@link org.geolatte.geom.PositionSequence PositionSequence}. The position type specifies
 * the coordinate layout, and the CRS specifies the axes and their units. For example,
 * {@link org.geolatte.geom.G2D G2D} stores longitude followed by latitude.
 *
 * <p>Create geometries with {@link org.geolatte.geom.Geometries Geometries} or the
 * {@link org.geolatte.geom.builder.DSL DSL}. The following creates a point in WGS 84:</p>
 *
 * <pre>{@code
 * import org.geolatte.geom.G2D;
 * import org.geolatte.geom.Point;
 * import static org.geolatte.geom.builder.DSL.g;
 * import static org.geolatte.geom.builder.DSL.point;
 * import static org.geolatte.geom.crs.CoordinateReferenceSystems.WGS84;
 *
 * Point<G2D> point = point(WGS84, g(4.35, 50.85));
 * }</pre>
 *
 * <p>For a sequence of coordinates expressed in the units of a particular CRS, pass that CRS
 * to a {@link org.geolatte.geom.PositionSequenceBuilders PositionSequenceBuilders} factory.
 * {@link org.geolatte.geom.GeometryOperations GeometryOperations} provides operations for
 * projected, geographic, and measured geometries.</p>
 */
package org.geolatte.geom;
