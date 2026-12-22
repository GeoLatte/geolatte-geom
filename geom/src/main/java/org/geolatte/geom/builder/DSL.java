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
 * Copyright (C) 2010 - 2012 and Ownership of code is shared by:
 * Qmino bvba - Romeinsestraat 18 - 3001 Heverlee  (http://www.qmino.com)
 * Geovise bvba - Generaal Eisenhowerlei 9 - 2140 Antwerpen (http://www.geovise.com)
 */

package org.geolatte.geom.builder;

import org.geolatte.geom.*;
import org.geolatte.geom.crs.CoordinateReferenceSystem;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Contains a Domain Specific Language for constructing Geometries.
 * <p>
 * The DSL has methods for creating {@code Position}s, {@code Geometry}s and {@code GeometryTokens}.
 * </p>
 * <p>
 * The methods for creating {@code Position}s are:
 * </p>
 * <ul>
 *     <li>g(lon, lat), g(lon,lat,height), gM(lon,lat, measure), and g(lon,lat,height, measure) for resp. {@code G2D}, {@code G3D}, {@code G2DM} and
 *     {@code G3DM} {@code Position} instances</li>
 *     <li>c(x,y), c(x,y,z), cM(x,y,measure), c(x,y,z,m) for resp. {@code C2D}, {@code C3D}, {@code C2DM} and {@code C3DM} {@code Position} instances</li>
 * </ul>
 * <p>
 * {@code GeometryToken}s are intermediate representations that are handy when creating a {@code Geometry} that is composed of {@code Geometry}s. It allows the
 * DSL user to specify the coordinate reference system only once.
 * </p>
 * Usage example:
 * <pre>
 * {@code
 *
 * import static org.geolatte.geom.builder.DSL.*;
 *
 *
 * public Polygon<C2D> createPolygon(CoordinateReferenceSystem<C2D> crs) {
 *     return polygon(crs, ring(c(0, 0), c(0, 1), c(1, 1), c(1, 0), c(0, 0)));
 * }
 *
 * }
 * </pre>
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 11/10/12
 */
public class DSL {

    private DSL(){
        //do nothing.
    }

    /**
     * Creates a projected 2D position token.
     *
     * @param x x or easting
     * @param y y or northing
     * @return a projected 2D PosToken
     */
    public static C2D c(double x, double y) {
        return new C2D(x, y);
    }

    /**
     * Creates a projected 3D position token
     *
     * @param x x or easting
     * @param y y or northing
     * @param z z or height
     * @return a projected 3D PosToken
     */
    public static C3D c(double x, double y, double z) {
        return new C3D(x, y, z);
    }

    /**
     * Creates a projected 2DM position token
     *
     * @param x x or easting
     * @param y y or northing
     * @param m measure value
     * @return a projected 2DM PosToken
     */
    public static C2DM cM(double x, double y, double m) {
        return new C2DM(x, y, m);
    }

    /**
     * Creates a projected 3DM position token
     *
     * @param x x or easting
     * @param y y or northing
     * @param z z or height
     * @param m measure value
     * @return a projected 3DM PosToken
     */
    public static C3DM c(double x, double y, double z, double m) {
        return new C3DM(x, y, z, m);
    }

    /**
     * Creates a geographic 2D position token
     *
     * @param lon longitude in degrees, in [-180, 360], normalized as in {@link G2D}
     * @param lat latitude in degrees, in [-90, 90]
     * @return a geographic 2D PosToken
     */
    public static G2D g(double lon, double lat) {
        return new G2D(lon, lat);
    }

    /**
     * Creates a geographic 3D position token
     *
     * @param lon longitude in degrees, in [-180, 360], normalized as in {@link G2D}
     * @param lat latitude in degrees, in [-90, 90]
     * @param height height
     * @return a geographic 3D PosToken
     */
    public static G3D g(double lon, double lat, double height) {
        return new G3D(lon, lat, height);
    }

    /**
     * Creates a geographic 2DM position token
     *
     * @param lon longitude in degrees, in [-180, 360], normalized as in {@link G2D}
     * @param lat latitude in degrees, in [-90, 90]
     * @param m   measure value
     * @return a geographic 2DM PosToken
     */
    public static G2DM gM(double lon, double lat, double m) {
        return new G2DM(lon, lat, m);
    }

    /**
     * Creates a geographic 3DM position token
     *
     * @param lon longitude in degrees, in [-180, 360], normalized as in {@link G2D}
     * @param lat latitude in degrees, in [-90, 90]
     * @param height height
     * @param m  measure value
     * @return a geographic 3DM PosToken
     */
    public static G3DM g(double lon, double lat, double height, double m) {
        return new G3DM(lon, lat, height, m);
    }

    /**
     * Creates a {@code Point}
     *
     * @param crs the {@code CoordinateReferenceSystem} for the {@code Point}
     * @param p the {@code Position} for the {@code Point}
     * @param <P> the {@code Position} type
     * @return a {@code Point} having the specified {@code Position} and {@code CoordinateReferenceSystem}
     */
    public static <P extends Position> Point<P> point(CoordinateReferenceSystem<P> crs, P p) {
        return new Point<>(p, crs);
    }

    /**
     * Creates an empty {@code Point}
     *
     * @param crs the {@code CoordinateReferenceSystem} for the {@code Point}
     * @param <P> the {@code Position} type
     * @return a {@code Point} having the specified {@code Position} and {@code CoordinateReferenceSystem}
     */
    public static <P extends Position> Point<P> point(CoordinateReferenceSystem<P> crs) {
        return new Point<>(crs);
    }

    /**
     * Creates a {@code PointToken}
     * @param position the {@code Position} for the {@code PointToken}
     * @param <P> the {@code Position} type
     * @return a {@code PointToken} having the specified {@code Position}
     */
    public static <P extends Position> PointToken<P> point(P position) {
        return new PointToken<>(position);
    }

    public static <P extends Position> EmptyPointToken<P> emptyPoint() {
        return new EmptyPointToken<>();
    }

    /**
     * Creates a {@code LineString}
     *
     * @param crs the {@code CoordinateReferenceSystem} for the {@code LineString}
     * @param positions the {@code Position}s for the {@code LineString}
     * @param <P> the {@code Position} type
     * @return a {@code LineString} having the specified {@code Position}s and {@code CoordinateReferenceSystem}
     */
    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> LineString<P> linestring(CoordinateReferenceSystem<P> crs, P... positions) {
        return new LineString<>(toSeq(crs, positions), crs);
    }

    /**
     * Creates a {@code LineStringToken}
     *
     * @param positions the {@code Position}s for the {@code LineStringToken}
     * @param <P> the {@code Position} type
     * @return a {@code LineStringToken} having the specified {@code Position}s
     */
    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> LineStringToken<P> linestring(P... positions) {
        return new LineStringToken<>(positions);
    }

    /**
     * Creates a {@code LinearRing}
     *
     * @param crs the {@code CoordinateReferenceSystem} for the {@code LinearRing}
     * @param positions the {@code Position}s for the {@code LinearRing}
     * @param <P> the {@code Position} type
     * @return a {@code LinearRing} having the specified {@code Position}s and {@code CoordinateReferenceSystem}
     */
    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> LinearRing<P> ring(CoordinateReferenceSystem<P> crs, P... positions) {
        return new LinearRing<>(toSeq(crs, positions), crs);
    }

    /**
     * Creates a {@code LinearRingToken}
     *
     * @param positions the {@code Position}s for the {@code LinearRingToken}
     * @param <P> the {@code Position} type
     * @return a {@code LinearRingToken} having the specified {@code Position}s
     */
    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> LinearRingToken<P> ring(P... positions) {
        return new LinearRingToken<>(positions);
    }

    private static <G> List<G> withFirst(G first, G[] rest) {
        List<G> members = new ArrayList<>(1 + rest.length);
        members.add(first);
        Collections.addAll(members, rest);
        return members;
    }

    /**
     * Creates a {@code GeometryCollection} from the specified {@code Geometry}s.
     * @param geometry the first constituent {@code Geometry}
     * @param geometries the rest of the constituent {@code Geometry}s
     * @param <P> the {@code Position} type
     * @return the {@code GeometryCollection} of the specified constituent {@code Geometry}s.
     */
    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> GeometryCollection<P> geometrycollection(Geometry<P> geometry, Geometry<P>... geometries) {
        return Geometries.mkGeometryCollection(withFirst(geometry, geometries));
    }

    /**
     * Creates a {@code GeometryCollection} from the specified {@code GeometryToken}s and {@code CoordinateReferenceSystem}.
     *
     * @param crs the {@code CoordinateReferenceSystem} for the {@code GeometryCollection}
     * @param tokens the {@code GeometryTokens} for the constituent {@code Geometry}s of the returned {@code GeometryCollection}
     * @param <P> the {@code Position} type
     * @return the {@code GeometryCollection} of the specified constituent {@code Geometry}s and {@code CoordinateReferenceSystem}
     */
    @SafeVarargs
    public static <P extends Position> GeometryCollection<P> geometrycollection(CoordinateReferenceSystem<P> crs, GeometryToken<P>... tokens) {
        if (tokens.length == 0) return new GeometryCollection<>(crs);
        List<Geometry<P>> parts = new ArrayList<>(tokens.length);
        for (GeometryToken<P> token : tokens) {
            parts.add(token.toGeometry(crs));
        }
        return Geometries.mkGeometryCollection(parts);
    }

    /**
     * Creates a {@code GeometryCollectionToken} of the specified {@code GeometryToken}s
     *
     * @param tokens the {@code GeometryToken}s that represent the constituent {@code Geometry}s of the returned {@code GeometryCollection}
     * @param <P> the {@code Position} type
     * @return the {@code GeometryCollectionToken} of the specified constituent {@code GeometryToken}s
     */
    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> GeometryCollectionToken<P> geometrycollection(GeometryToken<P>... tokens) {
        return new GeometryCollectionToken<>(tokens);
    }

    /**
     * Creates a {@code Polygon} from the specified outer ring (or hull) and inner rings (if any)
     *
     * @param hull the outer ring of the returned {@code Polygon}
     * @param rings the inner rings of the returned {@code Polygon}
     * @param <P> the {@code Position} type
     * @return the {@code Polygon} defined by the specified outer and inner rings.
     */
    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> Polygon<P> polygon(LinearRing<P> hull, LinearRing<P>... rings) {
        return new Polygon<>(hull, rings);
    }

    /**
     * Creates a {@code Polygon} from the specified ring tokens and {@code CoordinateReferenceSystem}
     *
     * @param crs the {@code CoordinateReferenceSystem} for the returned {@code Polygon}
     * @param tokens the {@code GeometryTokens} representing (in order) the outer and any inner rings
     * @param <P> the {@code Position} type
     * @return the {@code Polygon} defined by the specified coordinate reference system and ring tokens
     */
    @SafeVarargs
    public static <P extends Position> Polygon<P> polygon(CoordinateReferenceSystem<P> crs, LinearRingToken<P>... tokens) {
        if (tokens.length == 0) {
            return new Polygon<>(crs);
        }
        List<LinearRing<P>> rings = new ArrayList<>(tokens.length);
        for (LinearRingToken<P> token : tokens) {
            rings.add(token.toGeometry(crs));
        }
        return Geometries.mkPolygon(rings);
    }

    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> PolygonToken<P> polygon(LinearRingToken<P>... tokens) {
        return new PolygonToken<>(tokens);
    }

    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> MultiPoint<P> multipoint(Point<P> point, Point<P>... points) {
        return Geometries.mkMultiPoint(withFirst(point, points));
    }

    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> MultiPointToken<P> multipoint(PointToken<P>... tokens) {
        return new MultiPointToken<>(tokens);
    }

    public static <P extends Position> MultiPoint<P> multipoint(CoordinateReferenceSystem<P> crs) {
        return Geometries.mkEmptyMultiPoint(crs);
    }

    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> MultiPoint<P> multipoint(CoordinateReferenceSystem<P> crs, P... positions) {
        PositionSequence<P> ps = toSeq(crs, positions);
        return Geometries.mkMultiPoint(ps, crs);
    }

    @SafeVarargs
    public static <P extends Position> MultiPoint<P> multipoint(CoordinateReferenceSystem<P> crs, PointToken<P>... tokens) {

        if (tokens.length == 0) return new MultiPoint<>(crs);

        List<Point<P>> points = new ArrayList<>(tokens.length);
        for (PointToken<P> token : tokens) {
            points.add(token.toGeometry(crs));
        }
        return Geometries.mkMultiPoint(points);
    }

    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> MultiLineString<P> multilinestring(LineString<P> linestring, LineString<P>... lineStrings) {
        return Geometries.mkMultiLineString(withFirst(linestring, lineStrings));
    }

    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> MultiLineStringToken<P> multilinestring(LineStringToken<P>... tokens) {
        return new MultiLineStringToken<>(tokens);
    }

    @SafeVarargs
    public static <P extends Position> MultiLineString<P> multilinestring(CoordinateReferenceSystem<P> crs, LineStringToken<P>... tokens) {
        if (tokens.length == 0) return new MultiLineString<>(crs);
        List<LineString<P>> lineStrings = new ArrayList<>(tokens.length);
        for (LineStringToken<P> token : tokens) {
            lineStrings.add(token.toGeometry(crs));
        }
        return Geometries.mkMultiLineString(lineStrings);
    }

    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> MultiPolygon<P> multipolygon(Polygon<P> polygon, Polygon<P>... polygons) {
        return Geometries.mkMultiPolygon(withFirst(polygon, polygons));
    }

    @SafeVarargs
    @SuppressWarnings("varargs")
    public static <P extends Position> MultiPolygonToken<P> multipolygon(PolygonToken<P>... tokens) {
        return new MultiPolygonToken<>(tokens);
    }

    @SafeVarargs
    public static <P extends Position> MultiPolygon<P> multipolygon(CoordinateReferenceSystem<P> crs, PolygonToken<P>... tokens) {

        if (tokens.length == 0) return new MultiPolygon<>(crs);
        List<Polygon<P>> polygons = new ArrayList<>(tokens.length);
        for (PolygonToken<P> token : tokens) {
            polygons.add(token.toGeometry(crs));
        }
        return Geometries.mkMultiPolygon(polygons);
    }


    static <P extends Position> PositionSequence<P> toSeq(CoordinateReferenceSystem<P> crs, P[] positions) {
        PositionSequenceBuilder<P> builder = PositionSequenceBuilders.fixedSized(positions.length, crs);
        for (P t : positions) {
            builder.add(t);
        }
        return builder.toPositionSequence();
    }

    public abstract static class GeometryToken<P extends Position> {
        abstract Geometry<P> toGeometry(CoordinateReferenceSystem<P> crs);

    }

    public static class PointToken<P extends Position> extends GeometryToken<P> {
        private final P p;

        PointToken(P p) {
            this.p = p;
        }

        @Override
        Point<P> toGeometry(CoordinateReferenceSystem<P> crs) {
            return new Point<>(p, crs);
        }
    }

    public static class EmptyPointToken<P extends Position> extends PointToken<P> {

        EmptyPointToken() {
            super(null);
        }

        @Override
        Point<P> toGeometry(CoordinateReferenceSystem<P> crs) {
            return new Point<>(crs);
        }
    }


    public static class LineStringToken<P extends Position> extends GeometryToken<P> {
        private final P[] positions;


        LineStringToken(P[] positions) {
            this.positions = positions.clone();
        }

        @Override
        LineString<P> toGeometry(CoordinateReferenceSystem<P> crs) {
            return new LineString<>(toSeq(crs, positions), crs);
        }
    }

    public static class LinearRingToken<P extends Position> extends GeometryToken<P> {
        private final P[] positions;


        LinearRingToken(P[] positions) {
            this.positions = positions.clone();
        }

        @Override
        LinearRing<P> toGeometry(CoordinateReferenceSystem<P> crs) {
            return new LinearRing<>(toSeq(crs, positions), crs);
        }
    }


    public static class PolygonToken<P extends Position> extends GeometryToken<P> {
        private final LinearRingToken<P>[] ringTokens;

        PolygonToken(LinearRingToken<P>[] ringTokens) {
            this.ringTokens = ringTokens.clone();
        }

        @Override
        Polygon<P> toGeometry(CoordinateReferenceSystem<P> crs) {
            return polygon(crs, ringTokens);
        }

    }

    public static class GeometryCollectionToken<P extends Position> extends GeometryToken<P> {
        private final GeometryToken<P>[] tokens;


        GeometryCollectionToken(GeometryToken<P>[] tokens) {
            this.tokens = tokens.clone();
        }

        @Override
        AbstractGeometryCollection<P, Geometry<P>> toGeometry(CoordinateReferenceSystem<P> crs) {
            return geometrycollection(crs, tokens);
        }

    }

    public static class MultiPointToken<P extends Position> extends GeometryToken<P> {
        private final PointToken<P>[] tokens;

        MultiPointToken(PointToken<P>[] tokens) {
            this.tokens = tokens.clone();
        }

        @Override
        MultiPoint<P> toGeometry(CoordinateReferenceSystem<P> crs) {
            return multipoint(crs, tokens);
        }

    }


    public static class MultiLineStringToken<P extends Position> extends GeometryToken<P> {
        private final LineStringToken<P>[] tokens;

        MultiLineStringToken(LineStringToken<P>[] tokens) {
            this.tokens = tokens.clone();
        }

        @Override
        MultiLineString<P> toGeometry(CoordinateReferenceSystem<P> crs) {
            return multilinestring(crs, tokens);
        }

    }

    public static class MultiPolygonToken<P extends Position> extends GeometryToken<P> {
        private final PolygonToken<P>[] tokens;

        MultiPolygonToken(PolygonToken<P>[] tokens) {
            this.tokens = tokens.clone();
        }

        @Override
        MultiPolygon<P> toGeometry(CoordinateReferenceSystem<P> crs) {
            return multipolygon(crs, tokens);
        }

    }

}
