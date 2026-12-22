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
import org.geolatte.geom.cga.Grid;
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
 * <p><b>Guarantee.</b> All decisions are exact for the input doubles. The operation is decided on the exact
 * arrangement of the operands ({@link GeographicSelection}), and only its result is snap rounded to positions with
 * double longitudes and latitudes ({@link GeographicSnapRounder}, see {@code docs/geographic-overlay.md}):</p>
 * <ul>
 *     <li>the result is valid;</li>
 *     <li>operands that are disjoint have an empty intersection, however close they are; geometry that is not part
 *     of the exact result does not affect the result: it adds no vertex to it and cannot join parts of it;</li>
 *     <li>each vertex is a vertex or point of an operand that lies on the exact result, which does not move, or
 *     lies within 10<sup>&minus;15</sup> rad (6.4 nm) of a point where parts of the exact result meet, or of one of
 *     its arcs;</li>
 *     <li>the boundary, the lines and the points of the result lie within 1.1&middot;10<sup>&minus;15</sup> rad
 *     (7.04 nm) of those of the exact result, and the other way round;</li>
 *     <li>parts of the exact result that are within 10<sup>&minus;15</sup> rad of each other without touching can
 *     be joined, and parts that are thinner can collapse; these are dropped.</li>
 * </ul>
 *
 * <p><b>Fixed grids.</b> Each operation has an overload that rounds the result to a {@link Grid}: the double grid
 * above, or a fixed grid of longitudes and latitudes, whose cell size g is read in degrees, such as
 * {@code Grid.fixed("0.000001")}. The cell size must lie between 10<sup>&minus;10</sup> and 1, and divide 90, so
 * that the poles and the antimeridian are nodes. The operation is still decided exactly on the operands, and only
 * its result is rounded, now with a snap radius &rho; of about 0.71 g degrees of arc, half the diagonal of a cell
 * at the equator (see {@code docs/geographic-fixed-grid.md}):</p>
 * <ul>
 *     <li>the result is valid, and every vertex is a node of the grid, with the longitude 0 at the poles;</li>
 *     <li>a vertex or point of the exact result moves to its <i>owner</i>, the nearest vertex of the result, at
 *     most &rho; away; parts of the exact result that meet in a point meet in its owner;</li>
 *     <li>the boundary, the lines and the points of the result lie within &kappa;&rho; = 1.1 &rho; of those of the
 *     exact result, and the other way round;</li>
 *     <li>parts of the exact result within &rho; of each other can be joined, and parts thinner than about
 *     &kappa;&rho; can collapse: a polygon or line whose vertices all have one owner becomes a point, which is
 *     dropped.</li>
 * </ul>
 * <p>Rounding the result again can change it: an edge of the result can pass within &rho; of a vertex. The overlay
 * needs a position farther than 2&kappa;&rho; from the operands; for operands that cover the globe densely
 * compared with the cell size there may be none, and the operations throw an {@code IllegalArgumentException}.
 * {@link #reducePrecision} rounds a single geometry to a grid.</p>
 *
 * <p>The exterior ring of each polygon of the result is its ring with the largest region on its right: for a
 * polygon smaller than a hemisphere, its outer boundary. A result that covers the whole ellipsoid (such as the
 * union of a polygon and its complement) cannot be represented as a {@code Polygon}: the operations throw an
 * {@code IllegalArgumentException}.</p>
 *
 * <p>The result has the coordinate reference system of the first operand. Its vertices keep the Z and M coordinates
 * of the operands (of the first operand where both have a vertex); a new vertex gets the values interpolated along
 * the edge it was created on. Only vertices of the exact result give their values.</p>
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
     * @param grid the grid: {@link Grid#DOUBLE}, or a fixed grid in degrees, such as {@code Grid.fixed("0.000001")}
     * @return the points common to both geometries, rounded to the grid
     * @throws IllegalArgumentException as {@link #intersection(Geometry, Geometry)}, or if the cell size of the grid
     *                                  is not allowed, or no position away from the operands is found
     */
    public static <P extends Position> Geometry<P> intersection(Geometry<P> a, Geometry<P> b, Grid grid) {
        return overlay(a, b, Overlay.Operation.INTERSECTION, grid);
    }

    /**
     * @return the points of either geometry
     * @throws IllegalArgumentException as {@link #intersection}
     */
    public static <P extends Position> Geometry<P> union(Geometry<P> a, Geometry<P> b) {
        return overlay(a, b, Overlay.Operation.UNION);
    }

    /**
     * @return the points of either geometry, rounded to the grid
     * @throws IllegalArgumentException as {@link #intersection(Geometry, Geometry, Grid)}
     */
    public static <P extends Position> Geometry<P> union(Geometry<P> a, Geometry<P> b, Grid grid) {
        return overlay(a, b, Overlay.Operation.UNION, grid);
    }

    /**
     * @return the points of the first geometry that are not points of the second
     * @throws IllegalArgumentException as {@link #intersection}
     */
    public static <P extends Position> Geometry<P> difference(Geometry<P> a, Geometry<P> b) {
        return overlay(a, b, Overlay.Operation.DIFFERENCE);
    }

    /**
     * @return the points of the first geometry that are not points of the second, rounded to the grid
     * @throws IllegalArgumentException as {@link #intersection(Geometry, Geometry, Grid)}
     */
    public static <P extends Position> Geometry<P> difference(Geometry<P> a, Geometry<P> b, Grid grid) {
        return overlay(a, b, Overlay.Operation.DIFFERENCE, grid);
    }

    /**
     * @return the points of exactly one of the geometries
     * @throws IllegalArgumentException as {@link #intersection}
     */
    public static <P extends Position> Geometry<P> symDifference(Geometry<P> a, Geometry<P> b) {
        return overlay(a, b, Overlay.Operation.SYM_DIFFERENCE);
    }

    /**
     * @return the points of exactly one of the geometries, rounded to the grid
     * @throws IllegalArgumentException as {@link #intersection(Geometry, Geometry, Grid)}
     */
    public static <P extends Position> Geometry<P> symDifference(Geometry<P> a, Geometry<P> b, Grid grid) {
        return overlay(a, b, Overlay.Operation.SYM_DIFFERENCE, grid);
    }

    /**
     * Returns the complement of a geometry: the closure of the points of the ellipsoid that are not in it, which is
     * the ellipsoid minus the interior of its polygons. Lines and points have no interior, so they do not change it.
     * The complement of a polygon with a single ring is its {@code reverse}; that of a polygon with holes consists
     * of the outside of its exterior ring and of each hole. The geometry may be a collection whose members overlap.
     *
     * <p>The complement is decided exactly on the geometry and rounded as the result of the other operations, with
     * the same guarantee.</p>
     *
     * @return a Polygon or MultiPolygon, empty if the polygons of the geometry cover the whole ellipsoid
     * @throws IllegalArgumentException as {@link #intersection}, and if the geometry has no polygons (or only
     *                                  polygons that collapse), so that the result is the whole ellipsoid
     */
    public static <P extends Position> Geometry<P> complement(Geometry<P> geometry) {
        return complement(geometry, Grid.DOUBLE);
    }

    /**
     * @param grid the grid: {@link Grid#DOUBLE}, or a fixed grid in degrees, such as {@code Grid.fixed("0.000001")}
     * @return the complement of the geometry, as {@link #complement(Geometry)}, rounded to the grid
     * @throws IllegalArgumentException as {@link #complement(Geometry)}, or if the cell size of the grid is not
     *                                  allowed, or no position away from the geometry is found
     */
    public static <P extends Position> Geometry<P> complement(Geometry<P> geometry, Grid grid) {
        GeographicSnapRounder.SnapGrid snapGrid = GeographicSnapRounder.SnapGrid.of(Objects.requireNonNull(grid));
        GeographicElements elements = GeographicElements.withMeasures(geometry);
        if (elements.isEmpty()) throw wholeEllipsoid();
        return overlay(elements, new GeographicElements(), GeographicSelection.Rule.COMPLEMENT, snapGrid, 2,
                geometry.getCoordinateReferenceSystem());
    }

    /**
     * @return the union of the elements of the geometry: its point set, as a valid geometry
     * @throws IllegalArgumentException as {@link #intersection}
     */
    public static <P extends Position> Geometry<P> unaryUnion(Geometry<P> geometry) {
        return unaryUnion(geometry, Grid.DOUBLE);
    }

    /**
     * @return the union of the elements of the geometry: its point set, as a valid geometry, rounded to the grid
     * @throws IllegalArgumentException as {@link #intersection(Geometry, Geometry, Grid)}
     */
    public static <P extends Position> Geometry<P> unaryUnion(Geometry<P> geometry, Grid grid) {
        return overlay(geometry, Geometries.mkEmptyGeometryCollection(geometry.getCoordinateReferenceSystem()),
                Overlay.Operation.UNION, grid);
    }

    /**
     * Reduces the precision of a geometry to a grid: rounds it to the grid, and makes it valid. This is the same as
     * {@link #unaryUnion(Geometry, Grid)}: overlapping elements are merged, crossing lines are noded, and parts that
     * collapse to a lower dimension are dropped.
     *
     * @return the geometry, rounded to the grid, as a valid geometry
     * @throws IllegalArgumentException as {@link #intersection(Geometry, Geometry, Grid)}
     */
    public static <P extends Position> Geometry<P> reducePrecision(Geometry<P> geometry, Grid grid) {
        return unaryUnion(geometry, grid);
    }

    /**
     * @return the result of the operation on the geometries
     * @throws IllegalArgumentException as {@link #intersection}
     */
    public static <P extends Position> Geometry<P> overlay(Geometry<P> a, Geometry<P> b, Overlay.Operation op) {
        return overlay(a, b, op, Grid.DOUBLE);
    }

    /**
     * @return the result of the operation on the geometries, rounded to the grid
     * @throws IllegalArgumentException as {@link #intersection(Geometry, Geometry, Grid)}
     */
    public static <P extends Position> Geometry<P> overlay(Geometry<P> a, Geometry<P> b, Overlay.Operation op,
                                                           Grid grid) {
        Objects.requireNonNull(op);
        GeographicSnapRounder.SnapGrid snapGrid = GeographicSnapRounder.SnapGrid.of(Objects.requireNonNull(grid));
        GeographicElements ea = GeographicElements.withMeasures(a), eb = GeographicElements.withMeasures(b);
        CoordinateReferenceSystem<P> crs = a.getCoordinateReferenceSystem();
        int dimension = resultDimension(op, typeDimension(a), typeDimension(b));
        if (ea.isEmpty() && eb.isEmpty()) return empty(dimension, crs);
        return overlay(ea, eb, GeographicSelection.Rule.of(op), snapGrid, dimension, crs);
    }

    // the operation is decided on the exact arrangement of the operands; only what it selects is rounded
    private static <P extends Position> Geometry<P> overlay(GeographicElements a, GeographicElements b,
                                                            GeographicSelection.Rule op,
                                                            GeographicSnapRounder.SnapGrid grid, int dimension,
                                                            CoordinateReferenceSystem<P> crs) {
        GeographicSelection selection = GeographicSelection.of(a, b, op);
        if (selection.boundaryEdges == 0 && selection.everywhere) throw wholeEllipsoid();
        if (selection.isEmpty()) return empty(dimension, crs);
        GeographicOverlayGraph graph = new GeographicOverlayGraph(a, b, selection, op, grid);
        graph.label();
        graph.select(Overlay.Operation.UNION);
        return build(GeographicOverlayResult.of(graph, Overlay.Operation.UNION), dimension, crs);
    }

    private static IllegalArgumentException wholeEllipsoid() {
        return new IllegalArgumentException("The result is the whole ellipsoid, which a Polygon cannot represent");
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
