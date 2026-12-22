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
 * Copyright (C) 2010 - 2014 and Ownership of code is shared by:
 * Qmino bvba - Romeinsestraat 18 - 3001 Heverlee  (http://www.qmino.com)
 * Geovise bvba - Generaal Eisenhowerlei 9 - 2140 Antwerpen (http://www.geovise.com)
 */

package org.geolatte.geom;

import org.geolatte.geom.crs.CoordinateReferenceSystem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A Factory for {@code Geometry}s
 *
 * <p>This Factory allows generically creating Geometries</p>
 *
 * @author Karel Maesen, Geovise BVBA
 * creation-date: 5/15/14
 */
public class Geometries {

    /**
     * Creates an empty {@code Point} for a coordinate reference system
     *
     * @param crs the coordinate reference system for the created {@code Point}
     * @param <P> the type of {@code Position}
     * @return an empty {@code Point} with the specified coordinate reference system
     */
    public static <P extends Position> Point<P> mkEmptyPoint(CoordinateReferenceSystem<P> crs) {
        return new Point<>(crs);
    }


    /**
     * Creates an empty {@code LineString} for a coordinate reference system
     *
     * @param crs the coordinate reference system for the created {@code LineString}
     * @param <P> the type of {@code Position}
     * @return an empty {@code LineString} with the specified coordinate reference system
     */
    public static <P extends Position> LineString<P> mkEmptyLineString(CoordinateReferenceSystem<P> crs) {
        return new LineString<>(crs);
    }


    /**
     * Creates an empty {@code Polygon} for a coordinate reference system
     *
     * @param crs the coordinate reference system for the created {@code Polygon}
     * @param <P> the type of {@code Position}
     * @return an empty {@code Polygon} with the specified coordinate reference system
     */
    public static <P extends Position> Polygon<P> mkEmptyPolygon(CoordinateReferenceSystem<P> crs) {
        return new Polygon<>(crs);
    }

    /**
     * Creates an empty {@code MultiPoint} for a coordinate reference system
     *
     * @param crs the coordinate reference system for the created {@code MultiPoint}
     * @param <P> the type of {@code Position}
     * @return an empty {@code MultiPoint} with the specified coordinate reference system
     */
    public static <P extends Position> MultiPoint<P> mkEmptyMultiPoint(CoordinateReferenceSystem<P> crs) {
        return new MultiPoint<>(crs);
    }

    /**
     * Creates an empty {@code MultiLineString} for a coordinate reference system
     *
     * @param crs the coordinate reference system for the created {@code MultiLineString}
     * @param <P> the type of {@code Position}
     * @return an empty {@code MultiLineString} with the specified coordinate reference system
     */
    public static <P extends Position> MultiLineString<P> mkEmptyMultiLineString(CoordinateReferenceSystem<P> crs) {
        return new MultiLineString<>(crs);
    }

    /**
     * Creates an empty {@code MultiPolygon} for a coordinate reference system
     *
     * @param crs the coordinate reference system for the created {@code MultiPolygon}
     * @param <P> the type of {@code Position}
     * @return an empty {@code MultiPolygon} with the specified coordinate reference system
     */
    public static <P extends Position> MultiPolygon<P> mkEmptyMultiPolygon(CoordinateReferenceSystem<P> crs) {
        return new MultiPolygon<>(crs);
    }


    /**
     * Creates an empty {@code GeometryCollection} for a coordinate reference system
     *
     * @param crs the coordinate reference system for the created {@code GeometryCollection}
     * @param <P> the type of {@code Position}
     * @return an empty {@code GeometryCollection} with the specified coordinate reference system
     */
    public static <P extends Position> GeometryCollection<P> mkEmptyGeometryCollection(CoordinateReferenceSystem<P> crs) {
        return new GeometryCollection<>(crs);
    }

    /**
     * Creates an Empty geometry for the specified {@code GeometryType}
     * @param gtype the type to create
     * @param crs the coordinate reference system
     * @param <P> the type of {@code Position}
     * @return an empty {@code Geometry}  of the specified type and coordinate reference system
     */
    public static <P extends Position> Geometry<P> mkEmptyGeometry(GeometryType gtype, CoordinateReferenceSystem<P> crs) {
		return switch ( gtype ) {
		    case POINT -> mkEmptyPoint( crs );
		    case LINESTRING -> mkEmptyLineString( crs );
		    case POLYGON -> mkEmptyPolygon( crs );
		    case MULTIPOINT -> mkEmptyMultiPoint( crs );
		    case MULTILINESTRING -> mkEmptyMultiLineString( crs );
		    case MULTIPOLYGON -> mkEmptyMultiPolygon( crs );
		    case GEOMETRYCOLLECTION -> mkEmptyGeometryCollection( crs );
		    default -> throw new IllegalArgumentException( "Can't create empty geometry for type: " + gtype );
		};
    }

    /**
     * Creates a {@code Point} from a Position and coordinate reference system
     *
     * @param pos the position for the created {@code Point}
     * @param crs the coordinate reference system for the created {@code Point}
     * @param <P> the type of {@code Position}
     * @return a {@code Point} with the specified position and coordinate reference system
     */
    public static <P extends Position> Point<P> mkPoint(P pos, CoordinateReferenceSystem<P> crs) {
        return new Point<>(pos, crs);
    }

    /**
     * Creates a {@code LineString} from a {@code PositionSequence} and coordinate reference system
     *
     * @param seq the {@code PositionSequence} for the created {@code LineString}
     * @param crs the coordinate reference system for the created {@code LineString}
     * @param <P> the type of {@code Position}
     * @return a {@code LineString} with the specified positions and coordinate reference system
     */
    public static <P extends Position> LineString<P> mkLineString(PositionSequence<P> seq, CoordinateReferenceSystem<P> crs) {
        return new LineString<>(seq, crs);
    }

    /**
     * Creates a {@code LinearRing} from a {@code PositionSequence} and coordinate reference system
     *
     * @param seq the {@code PositionSequence} for the created {@code LinearRing}
     * @param crs the coordinate reference system for the created {@code LinearRing}
     * @param <P> the type of {@code Position}
     * @return a {@code LinearRing} with the specified positions and coordinate reference system
     */
    public static <P extends Position> LinearRing<P> mkLinearRing(PositionSequence<P> seq, CoordinateReferenceSystem<P> crs) {
        return new LinearRing<>(seq, crs);
    }

    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> Polygon<P> mkPolygon(LinearRing<P>... rings) {
        if (rings == null || rings.length == 0) {
            throw new IllegalArgumentException("An explicit CRS is required when there are no rings");
        }
        return new Polygon<>(rings[0], Arrays.copyOfRange(rings, 1, rings.length));
    }

    public static <P extends Position> Polygon<P> mkPolygon(List<LinearRing<P>> rings) {
        return mkPolygon(rings.toArray(Geometries::ringArray));
    }

    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> GeometryCollection<P> mkGeometryCollection(Geometry<P>... geometries) {
        return new GeometryCollection<>(geometries);
    }

    public static <P extends Position> GeometryCollection<P> mkGeometryCollection(List<Geometry<P>> geometries) {
        // Every list element is a Geometry<P>. The JVM array component type is Geometry.
        @SuppressWarnings("unchecked")
        Geometry<P>[] parts = (Geometry<P>[]) geometries.toArray(Geometry<?>[]::new);
        return mkGeometryCollection(parts);
    }


    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> MultiPoint<P> mkMultiPoint(Point<P>... points) {
        return new MultiPoint<>(points);
    }

    public static <P extends Position> MultiPoint<P> mkMultiPoint(List<Point<P>> points) {
        return mkMultiPoint(points.toArray(Geometries::pointArray));
    }

    public static <P extends Position> MultiPoint<P> mkMultiPoint(PositionSequence<P> positions, CoordinateReferenceSystem<P> crs) {
        if (positions.isEmpty()) return mkEmptyMultiPoint(crs);
        final List<Point<P>> points = new ArrayList<>(positions.size());
        positions.forEach(p -> points.add(mkPoint(p, crs)));
        return mkMultiPoint(points);
    }

    public static <P extends Position> MultiLineString<P> mkMultiLineString(List<LineString<P>> lineStrings) {
        return mkMultiLineString(lineStrings.toArray(Geometries::lineArray));
    }

    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> MultiLineString<P> mkMultiLineString(LineString<P>... linestrings) {
        return new MultiLineString<>(linestrings);
    }

    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> MultiPolygon<P> mkMultiPolygon(Polygon<P>... polygons) {
        return new MultiPolygon<>(polygons);
    }

    public static <P extends Position> MultiPolygon<P> mkMultiPolygon(List<Polygon<P>> polygons) {
        return mkMultiPolygon(polygons.toArray(Geometries::polygonArray));
    }


    public static <P extends Position> Geometry<P> mkGeometry(Class<?> geometryClass,
                                                              PositionSequence<P> positions,
                                                              CoordinateReferenceSystem<P> crs) {

        if (geometryClass == null) {
            throw new IllegalArgumentException("Null argument not allowed");
        }
        if (Point.class.isAssignableFrom(geometryClass)) {
            return new Point<>(positions, crs);
        }

        if (LinearRing.class.isAssignableFrom(geometryClass)) {
            return new LinearRing<>(positions, crs);
        }

        if (LineString.class.isAssignableFrom(geometryClass)) {
            return new LineString<>(positions, crs);
        }

        throw new IllegalStateException("Unknown Geometry class");
    }

    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> Geometry<P> mkGeometry(Class<?> geometryClass, Geometry<P>... parts) {
        if (parts == null || parts.length == 0) {
            throw new IllegalArgumentException("An explicit CRS is required when there are no geometry members");
        }
        return mkGeometryFromParts(geometryClass, Arrays.asList(parts), AbstractGeometryCollection.class);
    }

    public static <Q extends Position> Geometry<Q> mkGeometry(Class<?> geometryClass, CoordinateReferenceSystem<Q> crs) {
        if (Polygon.class.isAssignableFrom(geometryClass)) {
            return new Polygon<>(crs);
        }
        if (MultiLineString.class.isAssignableFrom(geometryClass)) {
            return new MultiLineString<>(crs);
        }
        if (MultiPoint.class.isAssignableFrom(geometryClass)) {
            return new MultiPoint<>(crs);
        }
        if (MultiPolygon.class.isAssignableFrom(geometryClass)) {
            return new MultiPolygon<>(crs);
        }
        if (GeometryCollection.class.isAssignableFrom(geometryClass)) {
            return new GeometryCollection<>(crs);
        }
        throw new IllegalStateException("Unknown Geometry class");
    }

    public static <P extends Position> Geometry<P> mkGeometry(Class<?> geometryClass, List<Geometry<P>> parts) {
        return mkGeometryFromParts(geometryClass, parts, GeometryCollection.class);
    }

    private static <P extends Position> Geometry<P> mkGeometryFromParts(Class<?> geometryClass, List<Geometry<P>> parts,
                                                                        Class<?> collectionBase) {
        if (Polygon.class.isAssignableFrom(geometryClass)) {
            return mkPolygon(parts.stream().map(part -> (LinearRing<P>) part).toArray(Geometries::ringArray));
        }
        if (MultiPoint.class.isAssignableFrom(geometryClass)) {
            return mkMultiPoint(parts.stream().map(part -> (Point<P>) part).toArray(Geometries::pointArray));
        }
        if (MultiLineString.class.isAssignableFrom(geometryClass)) {
            return mkMultiLineString(parts.stream().map(part -> (LineString<P>) part).toArray(Geometries::lineArray));
        }
        if (MultiPolygon.class.isAssignableFrom(geometryClass)) {
            return mkMultiPolygon(parts.stream().map(part -> (Polygon<P>) part).toArray(Geometries::polygonArray));
        }
        if (collectionBase.isAssignableFrom(geometryClass)) {
            return mkGeometryCollection(parts);
        }
        throw new IllegalStateException("Unknown Geometry class");
    }

    // Java arrays retain the geometry class at runtime. Callers fill them with members of the same position type P.
    @SuppressWarnings("unchecked")
    private static <P extends Position> LinearRing<P>[] ringArray(int size) {
        return (LinearRing<P>[]) new LinearRing<?>[size];
    }

    @SuppressWarnings("unchecked")
    private static <P extends Position> Point<P>[] pointArray(int size) {
        return (Point<P>[]) new Point<?>[size];
    }

    @SuppressWarnings("unchecked")
    private static <P extends Position> LineString<P>[] lineArray(int size) {
        return (LineString<P>[]) new LineString<?>[size];
    }

    @SuppressWarnings("unchecked")
    private static <P extends Position> Polygon<P>[] polygonArray(int size) {
        return (Polygon<P>[]) new Polygon<?>[size];
    }
}
