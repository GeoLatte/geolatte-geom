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
 * Copyright (C) 2010 - 2026 and Ownership of code is shared by:
 * Geovise bvba - Generaal Eisenhowerlei 9 - 2140 Antwerpen (http://www.geovise.com)
 */

package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.cga.Overlay;
import org.geolatte.geom.cga.geographic.GeographicOverlayGraph.Node;
import org.geolatte.geom.crs.CoordinateReferenceSystem;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The overlay operations on geographic geometries: intersection, union, difference, symmetric difference and the
 * union of the elements of one geometry. Edges are great elliptic arcs, and the interior of a polygon lies to the
 * left of each of its rings (the orientation rule of {@code GeographicGeometryOperations}), so a result can be
 * larger than a hemisphere. Only longitude and latitude are topological; the CRS must be geographic, in degrees.
 *
 * <p><b>Semantics.</b> A geometry is the union of its elements, as for {@link GeographicRelate}: the members of a
 * {@code GeometryCollection} may overlap, and each polygon must be valid. The result is the set of points for which
 * the operation holds, so it can mix dimensions; lower dimensional parts on higher dimensional parts are absorbed.
 * An empty result is an empty geometry of the dimension of the result: for an intersection the lower of the
 * dimensions of the operands, for a difference that of the first operand, otherwise the higher one.</p>
 *
 * <p><b>Guarantee.</b> All decisions are exact for the input doubles, and the result is snap rounded to positions
 * with double longitudes and latitudes ({@link GeographicSnapRounder}, see {@code docs/geographic-overlay.md}):</p>
 * <ul>
 *     <li>the result is valid;</li>
 *     <li>each vertex is a vertex or point of an operand, which does not move, or lies within
 *     10<sup>&minus;15</sup> rad (6.4 nm) of a crossing of two edges, or of an input edge;</li>
 *     <li>each edge lies within 1.1&middot;10<sup>&minus;15</sup> rad (7.04 nm) of the input edge it comes from;
 *     the operation is applied to the snap rounded operands, so the result is not within a bound of the exact
 *     result where parts of the operands are that close without touching;</li>
 *     <li>but operands that are disjoint are treated as such: their intersection is empty, their difference is the
 *     first operand, and their symmetric difference is their union;</li>
 *     <li>parts that are thinner than that can collapse; they are dropped;</li>
 *     <li>points are located in the snapped operands: exactly as in the input, unless an edge snaps onto them.</li>
 * </ul>
 *
 * <p>The exterior ring of each polygon of the result is its ring with the largest region on its right: for a
 * polygon smaller than a hemisphere, its outer boundary. A result that covers the whole ellipsoid (such as the
 * union of a polygon and its complement) cannot be represented as a {@code Polygon}: the operations throw an
 * {@code IllegalArgumentException}.</p>
 *
 * <p>The result has the coordinate reference system of the first operand. Its vertices keep the Z and M coordinates
 * of the operands (of the first operand where both have a vertex); a new vertex gets the values interpolated along
 * the edge it was created on.</p>
 */
public final class GeographicOverlay {

    private GeographicOverlay() {
    }

    /**
     * @return the points common to both geometries
     * @throws IllegalArgumentException if a CRS is not geographic or not in degrees, a coordinate is invalid, two
     *                                  consecutive positions are antipodal, or the result is the whole ellipsoid
     */
    public static <P extends Position> Geometry<P> intersection(Geometry<P> a, Geometry<P> b) {
        return overlay(a, b, Overlay.Operation.INTERSECTION);
    }

    /**
     * @return the points of either geometry
     * @throws IllegalArgumentException as {@link #intersection}
     */
    public static <P extends Position> Geometry<P> union(Geometry<P> a, Geometry<P> b) {
        return overlay(a, b, Overlay.Operation.UNION);
    }

    /**
     * @return the points of the first geometry that are not points of the second
     * @throws IllegalArgumentException as {@link #intersection}
     */
    public static <P extends Position> Geometry<P> difference(Geometry<P> a, Geometry<P> b) {
        return overlay(a, b, Overlay.Operation.DIFFERENCE);
    }

    /**
     * @return the points of exactly one of the geometries
     * @throws IllegalArgumentException as {@link #intersection}
     */
    public static <P extends Position> Geometry<P> symDifference(Geometry<P> a, Geometry<P> b) {
        return overlay(a, b, Overlay.Operation.SYM_DIFFERENCE);
    }

    /**
     * @return the union of the elements of the geometry: its point set, as a valid geometry
     * @throws IllegalArgumentException as {@link #intersection}
     */
    public static <P extends Position> Geometry<P> unaryUnion(Geometry<P> geometry) {
        return overlay(geometry, Geometries.mkEmptyGeometryCollection(geometry.getCoordinateReferenceSystem()),
                Overlay.Operation.UNION);
    }

    /**
     * @return the result of the operation on the geometries
     * @throws IllegalArgumentException as {@link #intersection}
     */
    public static <P extends Position> Geometry<P> overlay(Geometry<P> a, Geometry<P> b, Overlay.Operation op) {
        Objects.requireNonNull(op);
        GeographicElements ea = GeographicElements.withMeasures(a), eb = GeographicElements.withMeasures(b);
        CoordinateReferenceSystem<P> crs = a.getCoordinateReferenceSystem();
        int dimension = resultDimension(op, typeDimension(a), typeDimension(b));
        if (ea.isEmpty() && eb.isEmpty()) return empty(dimension, crs);
        if (op != Overlay.Operation.UNION && !ea.isEmpty() && !eb.isEmpty() && disjoint(ea, eb)) {
            // The graph is built from the snap rounded operands, and snap rounding can bring disjoint operands
            // together. The operation is decided here, on the input.
            switch (op) {
                case INTERSECTION:
                    return empty(dimension, crs);
                case DIFFERENCE:
                    // the first operand, noded and normalised as any result
                    eb = new GeographicElements();
                    break;
                default:
                    op = Overlay.Operation.UNION;
            }
        }
        GeographicOverlayGraph graph = new GeographicOverlayGraph(ea, eb);
        graph.label();
        graph.select(op);
        return build(GeographicOverlayResult.of(graph, op), dimension, crs);
    }

    // Do the operands have no point in common? Decided exactly on the input; false for operands that the relate
    // engine finds inconsistent (invalid polygons), which take the general path
    private static boolean disjoint(GeographicElements a, GeographicElements b) {
        GeographicRelateComputer computer = new GeographicRelateComputer(a, b);
        return computer.compute().isDisjoint() && computer.inconsistencies == 0;
    }

    /**
     * The union of the regions where the depth of the elements is positive, as a Polygon or MultiPolygon (empty if
     * there are none).
     *
     * @throws IllegalArgumentException if the result is the whole ellipsoid
     */
    static <P extends Position> Geometry<P> positive(GeographicElements elements, CoordinateReferenceSystem<P> crs) {
        if (elements.isEmpty()) return empty(2, crs);
        GeographicOverlayGraph graph = new GeographicOverlayGraph(elements, new GeographicElements());
        graph.label();
        graph.select(Overlay.Operation.UNION);
        return build(GeographicOverlayResult.of(graph, Overlay.Operation.UNION), 2, crs);
    }

    // ---------------------------------------------------------------------------------------------------------
    // the result geometry
    // ---------------------------------------------------------------------------------------------------------

    // the dimension of the geometry's type: of its members for a collection; -1 for an empty collection
    private static int typeDimension(Geometry<?> geometry) {
        if (geometry instanceof Point || geometry instanceof MultiPoint) return 0;
        if (geometry instanceof LineString || geometry instanceof MultiLineString) return 1;
        if (geometry instanceof Polygon || geometry instanceof MultiPolygon) return 2;
        int dimension = -1;
        if (geometry instanceof AbstractGeometryCollection) {
            AbstractGeometryCollection<?, ?> collection = (AbstractGeometryCollection<?, ?>) geometry;
            for (int i = 0; i < collection.getNumGeometries(); i++) {
                dimension = Math.max(dimension, typeDimension(collection.getGeometryN(i)));
            }
        }
        return dimension;
    }

    private static int resultDimension(Overlay.Operation op, int a, int b) {
        switch (op) {
            case INTERSECTION:
                return Math.min(a, b);
            case DIFFERENCE:
                return a;
            default:
                return Math.max(a, b);
        }
    }

    private static <P extends Position> Geometry<P> empty(int dimension, CoordinateReferenceSystem<P> crs) {
        switch (dimension) {
            case 0:
                return Geometries.mkEmptyPoint(crs);
            case 1:
                return Geometries.mkEmptyLineString(crs);
            case 2:
                return Geometries.mkEmptyPolygon(crs);
            default:
                return Geometries.mkEmptyGeometryCollection(crs);
        }
    }

    private static <P extends Position> Geometry<P> build(GeographicOverlayResult result, int dimension,
                                                          CoordinateReferenceSystem<P> crs) {
        PositionFactory<P> factory = new PositionFactory<>(crs);
        List<Polygon<P>> polygons = new ArrayList<>(result.polygons.size());
        for (List<List<Node>> rings : result.polygons) {
            List<LinearRing<P>> linearRings = new ArrayList<>(rings.size());
            for (List<Node> ring : rings) linearRings.add(new LinearRing<>(factory.sequence(ring, true), crs));
            polygons.add(Geometries.mkPolygon(linearRings));
        }
        List<LineString<P>> lines = new ArrayList<>(result.lines.size());
        for (List<Node> line : result.lines) lines.add(new LineString<>(factory.sequence(line, false), crs));
        List<Node> nodes = new ArrayList<>(result.points);
        nodes.sort((p, q) -> p.p.getLon() != q.p.getLon() ? Double.compare(p.p.getLon(), q.p.getLon())
                : Double.compare(p.p.getLat(), q.p.getLat()));
        List<Point<P>> points = new ArrayList<>(nodes.size());
        for (Node n : nodes) points.add(new Point<>(factory.position(n), crs));
        int kinds = (polygons.isEmpty() ? 0 : 1) + (lines.isEmpty() ? 0 : 1) + (points.isEmpty() ? 0 : 1);
        if (kinds == 0) return empty(dimension, crs);
        if (kinds > 1) {
            List<Geometry<P>> parts = new ArrayList<>(polygons.size() + lines.size() + points.size());
            parts.addAll(polygons);
            parts.addAll(lines);
            parts.addAll(points);
            return Geometries.mkGeometryCollection(parts);
        }
        if (!polygons.isEmpty()) return polygons.size() == 1 ? polygons.get(0) : Geometries.mkMultiPolygon(polygons);
        if (!lines.isEmpty()) return lines.size() == 1 ? lines.get(0) : Geometries.mkMultiLineString(lines);
        return points.size() == 1 ? points.get(0) : Geometries.mkMultiPoint(points);
    }

    private static final class PositionFactory<P extends Position> {
        private final CoordinateReferenceSystem<P> crs;
        private final int dimension, zIndex, mIndex;

        PositionFactory(CoordinateReferenceSystem<P> crs) {
            this.crs = crs;
            this.dimension = crs.getCoordinateDimension();
            this.zIndex = crs.hasZ() ? 2 : -1;
            this.mIndex = crs.hasM() ? dimension - 1 : -1;
        }

        double[] coordinates(Node n) {
            double[] c = new double[dimension];
            c[0] = n.p.getLon();
            c[1] = n.p.getLat();
            if (zIndex >= 0) c[zIndex] = n.z;
            if (mIndex >= 0) c[mIndex] = n.m;
            return c;
        }

        P position(Node n) {
            return Positions.mkPosition(crs, coordinates(n));
        }

        PositionSequence<P> sequence(List<Node> nodes, boolean close) {
            PositionSequenceBuilder<P> builder =
                    PositionSequenceBuilders.fixedSized(nodes.size() + (close ? 1 : 0), crs.getPositionClass());
            for (Node node : nodes) builder.add(coordinates(node));
            if (close) builder.add(coordinates(nodes.get(0)));
            return builder.toPositionSequence();
        }
    }
}
