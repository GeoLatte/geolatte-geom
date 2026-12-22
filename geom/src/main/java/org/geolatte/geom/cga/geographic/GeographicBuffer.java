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
 * Qmino bvba - Romeinsestraat 18 - 3001 Heverlee  (http://www.qmino.com)
 * Geovise bvba - Generaal Eisenhowerlei 9 - 2140 Antwerpen (http://www.geovise.com)
 */

package org.geolatte.geom.cga.geographic;

import org.geolatte.geom.*;
import org.geolatte.geom.GeographicGeometryOperations.EarthModel;
import org.geolatte.geom.cga.BufferParameters;
import org.geolatte.geom.cga.Grid;
import org.geolatte.geom.cga.geographic.exact.EllipsoidConstructions;
import org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates;
import org.geolatte.geom.cga.geographic.exact.FixedLonLatGrid;
import org.geolatte.geom.crs.CoordinateReferenceSystem;
import org.geolatte.geom.crs.CoordinateReferenceSystems;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The buffer of a geometry with a geographic coordinate reference system: for a positive distance d the points within
 * distance d of the geometry, for a negative distance the points of its polygons farther than |d| from their
 * boundary (lines and points then give nothing), and for 0 the union of its polygons. Edges are great elliptic arcs.
 * The distance is the geodesic distance on the ellipsoid ({@link EarthModel#SPHEROID}, the default), or the distance
 * on the sphere of radius R&#8321; ({@link EarthModel#SPHERE}).
 *
 * <p><b>Method.</b> As the planar {@code Buffer}: each ring, line and point gives a closed raw offset curve
 * ({@link GeographicOffsetCurve}), the path plus the boundaries of its pieces (a quadrilateral per edge, a wedge per
 * join or cap). The pieces are built with GeographicLib's {@code Direct}, so their round parts lie on true geodesic
 * circles. The curves go into the overlay graph of {@link GeographicOverlay} as rings whose winding numbers add up;
 * the faces where the sum is positive form the result. On the sphere a winding number needs a reference: the depth
 * at the reference position is the depth of the input polygons there, plus the number of pieces that contain it,
 * computed exactly.</p>
 *
 * <p><b>Accuracy.</b> The pieces are built at a slightly reduced distance d &minus; &epsilon;, with &epsilon; about
 * 10<sup>&minus;3</sup> d, so that with round joins and caps every point of the result lies within distance d of the
 * geometry (see {@code docs/geographic-buffer.md}). As in the plane, round arcs are approximated by chords with q
 * segments per quadrant, so the result contains the points within about (d &minus; &epsilon;) cos(3&pi;/8q) of the
 * geometry. Mitres and square caps reach beyond d by their definition.</p>
 *
 * <p><b>Fixed grids.</b> On a fixed grid of longitudes and latitudes the buffer is the buffer on the double grid,
 * rounded with {@link GeographicOverlay#reducePrecision(Geometry, Grid)}. Its boundary then lies within &kappa;&rho;
 * of that of the buffer on the double grid, about 0.78 g degrees of arc for the cell size g, and the other way round
 * (see {@code docs/geographic-fixed-grid.md}, &sect;7). It is therefore no longer certain to lie within distance d
 * of the geometry, as for the planar buffer on a fixed grid; parts thinner than about a cell collapse.</p>
 */
public final class GeographicBuffer {

    private GeographicBuffer() {
    }

    /**
     * The buffer with the default parameters, on the ellipsoid.
     */
    public static <P extends Position> Geometry<P> buffer(Geometry<P> geometry, double distance) {
        return buffer(geometry, distance, BufferParameters.DEFAULT, EarthModel.SPHEROID);
    }

    /**
     * The buffer with the given parameters, on the ellipsoid.
     */
    public static <P extends Position> Geometry<P> buffer(Geometry<P> geometry, double distance,
                                                          BufferParameters parameters) {
        return buffer(geometry, distance, parameters, EarthModel.SPHEROID);
    }

    /**
     * The buffer with the given parameters and model of the earth.
     *
     * @return a Polygon or MultiPolygon, possibly empty, without Z or M
     * @throws IllegalArgumentException if the distance is NaN, larger than 5 000 km in absolute value (or than
     *                                  0.8 b&sup2;/a, or 0.8 times the radius of the sphere, on a smaller body), or
     *                                  not 0 and smaller than 1 &micro;m in absolute value; if the ellipsoid is
     *                                  prolate; if the unit of the CRS is not the degree, or a coordinate is
     *                                  invalid; or if the buffer is the whole ellipsoid
     */
    public static <P extends Position> Geometry<P> buffer(Geometry<P> geometry, double distance,
                                                          BufferParameters parameters, EarthModel model) {
        Objects.requireNonNull(geometry);
        Objects.requireNonNull(parameters);
        Objects.requireNonNull(model);
        Frame frame = Frame.forTopology(geometry);
        double max = GeographicOffsets.maxDistance(frame, model);
        if (!(Math.abs(distance) <= max)) {
            throw new IllegalArgumentException("The buffer distance must be at most " + max
                    + " m in absolute value: " + distance);
        }
        if (distance != 0 && Math.abs(distance) < GeographicOffsets.MIN_DISTANCE) {
            throw new IllegalArgumentException("The buffer distance must be 0, or at least "
                    + GeographicOffsets.MIN_DISTANCE + " m in absolute value: " + distance);
        }
        CoordinateReferenceSystem<P> crs = geometry.getCoordinateReferenceSystem();
        GeographicElements elements = GeographicElements.of(geometry);
        if (distance < 0 && elements.polygonCount() > 1
                && !(geometry instanceof Polygon || geometry instanceof MultiPolygon)) {
            // the polygons of a collection may overlap
            elements = GeographicElements.of(GeographicOverlay.unaryUnion(geometry));
        }
        if (distance == 0 || (distance < 0 && elements.polygonCount() == 0)) {
            return GeographicOverlay.positive(polygons(elements), crs);
        }
        return GeographicOverlay.positive(curves(elements, frame, distance, parameters, model), crs);
    }

    /**
     * The buffer with the given parameters and model of the earth, rounded to the grid.
     *
     * @return a Polygon or MultiPolygon, possibly empty, without Z or M, whose vertices are nodes of the grid
     * @throws IllegalArgumentException as {@link #buffer(Geometry, double, BufferParameters, EarthModel)}; if the
     *                                  cell size of the grid is not allowed (see {@link GeographicOverlay}); or if
     *                                  the buffer covers the globe so densely, compared with the cell size, that the
     *                                  overlay finds no reference position
     */
    public static <P extends Position> Geometry<P> buffer(Geometry<P> geometry, double distance,
                                                          BufferParameters parameters, EarthModel model, Grid grid) {
        Objects.requireNonNull(grid);
        if (!grid.isFixed()) return buffer(geometry, distance, parameters, model);
        // check the cell size before the buffer is computed
        FixedLonLatGrid.of(grid.cellSize());
        return GeographicOverlay.reducePrecision(buffer(geometry, distance, parameters, model), grid);
    }

    // the polygons of the elements only
    private static GeographicElements polygons(GeographicElements elements) {
        GeographicElements result = new GeographicElements();
        for (GeographicElements.Chain c : elements.chains) {
            if (c.kind == GeographicElements.RING) {
                result.chains.add(c);
                result.ringCount++;
            }
        }
        result.ringsPerPolygon.addAll(elements.ringsPerPolygon);
        if (result.ringCount > 0) result.dimension = 2;
        return result;
    }

    // the closed curves, whose winding numbers, with the depth at a reference position, are positive in the buffer
    private static GeographicElements curves(GeographicElements elements, Frame frame, double distance,
                                             BufferParameters parameters, EarthModel model) {
        double d = Math.abs(distance);
        int sign = distance > 0 ? 1 : -1;
        GeographicOffsets offsets = new GeographicOffsets(frame, model, d);
        GeographicOffsetCurve offset = new GeographicOffsetCurve(offsets, parameters);
        double r = offsets.reduced;
        // with round joins, the input is simplified with tolerance h; a chord that cut off vertices off its great
        // ellipse is offset by r - h
        double h = parameters.getJoin() == BufferParameters.Join.ROUND ? parameters.getSimplifyFactor() * d : 0;
        double shallow = r - h;
        GeographicSimplifier simplifier = h > 0 ? new GeographicSimplifier(h / offsets.rho()) : null;
        List<GeographicElements.Chain> rings = new ArrayList<>();
        for (GeographicElements.Chain c : elements.chains) if (c.kind == GeographicElements.RING) rings.add(c);
        GeographicSimplifier.Simplified[] simplified = simplifyRings(rings, elements, simplifier, distance, h);
        List<NVector[]> curves = new ArrayList<>();
        List<GeographicElements> unions = new ArrayList<>();
        for (int j = 0; j < rings.size(); j++) {
            NVector[] vs = rings.get(j).vs;
            closedPath(offset, vs, distance < 0, simplified[j], r, shallow);
            addCurves(curves, unions, offset, sign);
        }
        if (distance > 0) {
            for (GeographicElements.Chain c : elements.chains) {
                if (c.kind != GeographicElements.LINE) continue;
                NVector[] vs = c.vs;
                int k = vs.length - 1;
                if (k == 0) {
                    add(curves, offset.point(vs[0]), 1);
                } else if (k >= 3 && EllipsoidPredicates.samePosition(vs[0], vs[k])) {
                    // a closed line: both sides of the ring
                    GeographicSimplifier.Simplified s = simplifier == null ? null : simplifier.simplify(vs, true, false);
                    for (boolean reverse : new boolean[]{false, true}) {
                        closedPath(offset, vs, reverse, s, r, shallow);
                        addCurves(curves, unions, offset, 1);
                    }
                } else {
                    boolean keepEnds = parameters.getEndCap() != BufferParameters.EndCap.ROUND;
                    GeographicSimplifier.Simplified s = simplifier == null ? null
                            : simplifier.simplify(vs, false, keepEnds);
                    if (s == null) {
                        offset.line(vs, null);
                    } else {
                        int m = s.kept.length - 1;
                        double[] depth = new double[2 * m];
                        for (int t = 0; t < m; t++) {
                            depth[t] = cutOff(s, t) ? shallow : r;
                            // arc m + t runs back along chord m - 1 - t
                            depth[m + t] = cutOff(s, m - 1 - t) ? shallow : r;
                        }
                        offset.line(select(vs, s.kept), depth);
                    }
                    addCurves(curves, unions, offset, 1);
                }
            }
            for (NVector p : elements.points) add(curves, offset.point(p), 1);
        }
        PieceCounter counter = new PieceCounter(offset.pieces());
        GeographicElements input = elements;
        return GeographicElements.curves(curves, x -> {
            int depth = counter.count(x);
            for (GeographicElements u : unions) depth += GeographicOverlayGraph.depthAt(u, x);
            return GeographicOverlayGraph.depthAt(input, x) + sign * depth;
        }, counter.parts());
    }

    // the number of spikes per chunk, and the largest number of vertices between two spikes of a group
    private static final int MAX_SPIKES = 2, GAP = 8;

    /**
     * Adds the curves of the path of the offset curve, counted with the sign: the offset curve, or for a path with
     * long spikes, that curve with the groups of spikes cut out (see {@link GeographicOffsetCurve#local}) plus, per
     * group, the rings of the union of its chunks, which go to {@code unions} for the depth at the reference. The
     * chunks of a group are united pairwise, level by level, so that each union involves few spikes.
     */
    private static void addCurves(List<NVector[]> curves, List<GeographicElements> unions,
                                  GeographicOffsetCurve offset, int sign) {
        if (offset.spikes() == 0) {
            add(curves, offset.curve(), sign);
            return;
        }
        List<List<GeographicOffsetCurve.Chunk>> groups = new ArrayList<>();
        add(curves, offset.local(MAX_SPIKES, GAP, groups), sign);
        for (List<GeographicOffsetCurve.Chunk> chunks : groups) {
            List<GeographicElements> level = new ArrayList<>(chunks.size());
            for (GeographicOffsetCurve.Chunk c : chunks) {
                PieceCounter counter = new PieceCounter(c.pieces);
                level.add(union(GeographicElements.curves(java.util.Collections.singletonList(c.curve),
                        counter::count, counter.parts())));
            }
            while (level.size() > 1) {
                List<GeographicElements> merged = new ArrayList<>((level.size() + 1) / 2);
                for (int i = 0; i < level.size(); i += 2) {
                    if (i + 1 == level.size()) {
                        merged.add(level.get(i));
                    } else {
                        GeographicElements a = level.get(i), b = level.get(i + 1);
                        List<NVector[]> rings = new ArrayList<>();
                        for (GeographicElements.Chain c : a.chains) rings.add(c.vs);
                        for (GeographicElements.Chain c : b.chains) rings.add(c.vs);
                        merged.add(union(GeographicElements.curves(rings,
                                x -> GeographicOverlayGraph.depthAt(a, x) + GeographicOverlayGraph.depthAt(b, x),
                                null)));
                    }
                }
                level = merged;
            }
            GeographicElements union = level.get(0);
            if (union.isEmpty()) continue;
            unions.add(union);
            for (GeographicElements.Chain c : union.chains) add(curves, c.vs, sign);
        }
    }

    // the union of the regions where the depth of the elements is positive, as the elements of its polygons
    private static GeographicElements union(GeographicElements elements) {
        return GeographicElements.of(GeographicOverlay.positive(elements, CoordinateReferenceSystems.WGS84));
    }

    /**
     * Sets the path of a closed ring (closed array), in order or reversed, with the buffer to its right; simplified
     * if given.
     */
    private static void closedPath(GeographicOffsetCurve offset, NVector[] vs, boolean reverse,
                                   GeographicSimplifier.Simplified simplified, double r, double shallow) {
        int k = vs.length - 1;
        if (simplified == null) {
            offset.path(path(vs, k, reverse), k, -1, -1, null);
            return;
        }
        int[] kept = simplified.kept;
        int n = kept.length;
        NVector[] path = new NVector[n];
        double[] depth = new double[n];
        for (int i = 0; i < n; i++) {
            path[i] = vs[kept[reverse ? n - 1 - i : i]];
            // arc i is chord i, or chord n - 2 - i backwards
            depth[i] = cutOff(simplified, reverse ? Math.floorMod(n - 2 - i, n) : i) ? shallow : r;
        }
        offset.path(path, n, -1, -1, depth);
    }

    /**
     * Whether chord t cut off a vertex that does not lie on its great ellipse, on either side. Its offset is then
     * reduced by the tolerance h: its points lie within h of the part of the input that it replaces, so a point
     * within r - h of the chord is within r of the input (see {@code docs/geographic-buffer.md}, &sect;5). Unlike
     * the plane, vertices cut off on the side of the buffer count too: that the input then lies between the chord
     * and its offset, so that its points stay within r, needs a separation property that is not proven on the
     * ellipsoid.
     */
    private static boolean cutOff(GeographicSimplifier.Simplified simplified, int t) {
        return simplified.left[t] || simplified.right[t];
    }

    /**
     * The simplified rings, or null for a ring that is used as it is. The simplified polygons must be valid, with
     * their rings bounding the same side: per polygon for a positive distance, all together for a negative one.
     * Where that fails, the polygons are used as they are.
     */
    private static GeographicSimplifier.Simplified[] simplifyRings(List<GeographicElements.Chain> rings,
                                                                   GeographicElements elements,
                                                                   GeographicSimplifier simplifier,
                                                                   double distance, double h) {
        int n = rings.size();
        GeographicSimplifier.Simplified[] simplified = new GeographicSimplifier.Simplified[n];
        if (simplifier == null || n == 0) return simplified;
        boolean any = false;
        for (int j = 0; j < n; j++) {
            NVector[] vs = rings.get(j).vs;
            simplified[j] = simplifier.simplify(vs, true, false);
            if (simplified[j] != null && !sameSide(vs, select(vs, simplified[j].kept), h)) simplified[j] = null;
            any |= simplified[j] != null;
        }
        if (!any) return simplified;
        List<List<Integer>> polygons = new ArrayList<>();
        for (int j = 0; j < n; j++) {
            int id = rings.get(j).polygon;
            while (polygons.size() <= id) polygons.add(new ArrayList<>());
            polygons.get(id).add(j);
        }
        List<Polygon<G2D>> all = new ArrayList<>();
        for (List<Integer> polygon : polygons) {
            if (polygon.isEmpty()) continue;
            boolean changed = false;
            for (int j : polygon) changed |= simplified[j] != null;
            Polygon<G2D> p = polygon(rings, polygon, simplified);
            if (distance > 0 && changed && !GeographicValidity.isValid(p)) {
                for (int j : polygon) simplified[j] = null;
            }
            all.add(p);
        }
        if (distance < 0 && !GeographicValidity.isValid(all.size() == 1 ? all.get(0) : Geometries.mkMultiPolygon(all))) {
            java.util.Arrays.fill(simplified, null);
        }
        return simplified;
    }

    // whether the simplified ring bounds the same side as the ring: their areas differ by less than they would if
    // it bounded the other side (by at most about the perimeter times h, as each dropped vertex lies within h of
    // its chord)
    private static boolean sameSide(NVector[] ring, NVector[] simplified, double h) {
        Polygon<G2D> a = polygon(ring), b = polygon(close(simplified));
        double radius = (2 * 6378137 + 6378137 * (1 - 1 / 298.257223563)) / 3;   // the rings are in WGS 84
        double total = 4 * Math.PI * radius * radius;
        double areaA = GeographicArea.of(a, EarthModel.SPHERE), areaB = GeographicArea.of(b, EarthModel.SPHERE);
        double perimeter = GeodesicMeasures.length(a, EarthModel.SPHERE);
        double allowed = 4 * perimeter * h + 1;
        return Math.abs(areaA - areaB) <= allowed && Math.abs(areaA - areaB) < total / 4;
    }

    private static NVector[] close(NVector[] vs) {
        NVector[] closed = java.util.Arrays.copyOf(vs, vs.length + 1);
        closed[vs.length] = vs[0];
        return closed;
    }

    private static Polygon<G2D> polygon(NVector[] closed) {
        return new Polygon<>(ring(closed));
    }

    private static LinearRing<G2D> ring(NVector[] closed) {
        PositionSequenceBuilder<G2D> b = PositionSequenceBuilders.fixedSized(closed.length, G2D.class);
        for (NVector v : closed) b.add(v.getLon(), v.getLat());
        return new LinearRing<>(b.toPositionSequence(), CoordinateReferenceSystems.WGS84);
    }

    private static Polygon<G2D> polygon(List<GeographicElements.Chain> rings, List<Integer> indices,
                                        GeographicSimplifier.Simplified[] simplified) {
        List<LinearRing<G2D>> linearRings = new ArrayList<>(indices.size());
        for (int j : indices) {
            NVector[] vs = rings.get(j).vs;
            linearRings.add(ring(simplified[j] == null ? vs : close(select(vs, simplified[j].kept))));
        }
        return Geometries.mkPolygon(linearRings);
    }

    private static NVector[] select(NVector[] vs, int[] indices) {
        NVector[] result = new NVector[indices.length];
        for (int i = 0; i < indices.length; i++) result[i] = vs[indices[i]];
        return result;
    }

    // the first k positions, in order or reversed
    private static NVector[] path(NVector[] vs, int k, boolean reverse) {
        NVector[] path = new NVector[k];
        for (int i = 0; i < k; i++) path[i] = vs[reverse ? k - 1 - i : i];
        return path;
    }

    private static void add(List<NVector[]> curves, NVector[] curve, int sign) {
        if (curve == null) return;
        if (sign > 0) {
            curves.add(curve);
        } else {
            NVector[] reversed = new NVector[curve.length];
            for (int i = 0; i < curve.length; i++) reversed[i] = curve[curve.length - 1 - i];
            curves.add(reversed);
        }
    }

    /**
     * The winding numbers of the pieces at a position, summed.
     *
     * <p>On the sphere the winding number of a closed chain is defined only up to a constant. That of a piece is
     * taken relative to its outside position y, which lies outside the region that the chain sweeps
     * ({@code docs/geographic-buffer.md}, &sect;2.4): it is then 0 wherever the piece cannot reach.</p>
     *
     * <p>The winding number of a chain at x relative to y is that of its parts: each chain is cut into parts that
     * each lie in an open hemisphere around a centre c, with a margin. A hemisphere is convex for edges shorter than
     * a half turn, so the part lies in the smallest cap around c that contains its vertices. Its winding number
     * relative to &minus;c is the number of times a walk from &minus;c enters it, minus the times it leaves it, and
     * it is 0 outside that cap. The count of a piece is the sum of those of its parts at x minus that sum at y;
     * the latter is 0 unless y lies in the cap of a part, which does not happen for the pieces of the buffer.</p>
     *
     * <p>Edges longer than a quarter turn first get a vertex at a quarter turn ({@link
     * EllipsoidConstructions#quarter}), so that parts can shrink. That vertex is within 1.2&middot;10<sup>&minus;16
     * </sup> rad of the edge. A chain is cut along the chord between two of its vertices, which the two parts
     * traverse in opposite directions, so their counts add up to that of the chain. The positions at which the count
     * is taken must not lie on the edge of a part: the reference position of the overlay graph avoids them
     * ({@link #parts()}), and an outside position that lies on one is moved by 10<sup>&minus;6</sup> rad, which
     * keeps it outside the region.</p>
     */
    private static final class PieceCounter {
        /** the least cosine of the angle between the centre of a part and its vertices */
        private static final double MARGIN = 1e-9;
        private final List<NVector[]> parts = new ArrayList<>();
        /** per part: its centre (a unit vector) and the cosine of the radius of its cap, minus the margin */
        private final List<double[]> caps = new ArrayList<>();
        private final List<NVector> far = new ArrayList<>();
        /** the sum over the pieces of the counts of their parts at their outside positions */
        private int offset;

        PieceCounter(List<GeographicOffsetCurve.Piece> pieces) {
            for (GeographicOffsetCurve.Piece p : pieces) {
                int first = parts.size();
                add(subdivided(p.chain), 0);
                offset += count(outside(p.outside, first), first, parts.size());
            }
        }

        /** The parts, as closed chains: their edges are those of the pieces, refined, and the chords between parts. */
        List<NVector[]> parts() {
            return parts;
        }

        int count(NVector r) {
            return count(r, 0, parts.size()) - offset;
        }

        // the outside position y, or y moved a little if it lies on an edge of a part from index first on whose cap
        // contains it
        private NVector outside(NVector y, int first) {
            for (int attempt = 0; attempt < 8; attempt++) {
                NVector candidate = y;
                if (attempt > 0) {
                    double[] u = BoxTree.unit(y);
                    u[attempt % 3] += 1e-6 * (attempt < 4 ? 1 : -1);
                    candidate = new NVector(u[0], u[1], u[2]);
                }
                if (!onPart(candidate, first)) return candidate;
            }
            throw new IllegalStateException("No position outside a piece of the buffer avoids its parts");
        }

        // whether the position lies on an edge of a part from index first on whose cap contains it
        private boolean onPart(NVector y, int first) {
            double[] u = BoxTree.unit(y);
            for (int i = first; i < parts.size(); i++) {
                double[] cap = caps.get(i);
                if (dot(u, cap) < cap[3]) continue;
                NVector[] c = parts.get(i);
                for (int j = 0; j + 1 < c.length; j++) {
                    if (EllipsoidPredicates.orientation(c[j], c[j + 1], y) != 0) continue;
                    if (EllipsoidPredicates.antipodal(c[j], c[j + 1])) return true;
                    if (EllipsoidPredicates.samePosition(c[j], c[j + 1])) {
                        if (EllipsoidPredicates.samePosition(c[j], y)) return true;
                    } else if (EllipsoidPredicates.onEdge(c[j], c[j + 1], y)) {
                        return true;
                    }
                }
            }
            return false;
        }

        // the closed chain with a vertex at a quarter turn on every edge that is longer
        private static NVector[] subdivided(NVector[] c) {
            List<NVector> result = new ArrayList<>(c.length + 4);
            for (int j = 0; j + 1 < c.length; j++) {
                NVector a = c[j], b = c[j + 1];
                result.add(a);
                // longer than a quarter turn, so that the point at a quarter turn lies on the edge; the rest is
                // shorter than a quarter turn
                if (dot(BoxTree.unit(a), BoxTree.unit(b)) < -1e-12) result.add(EllipsoidConstructions.quarter(a, b));
            }
            result.add(c[c.length - 1]);
            return result.toArray(new NVector[0]);
        }

        private static double dot(double[] u, double[] v) {
            return u[0] * v[0] + u[1] * v[1] + u[2] * v[2];
        }

        private void add(NVector[] c, int level) {
            int m = c.length - 1;                 // the number of edges; c[m] is c[0]
            if (m < 3) return;                    // there and back: no winding
            double[] cap = cap(c);
            if (cap != null) {
                parts.add(c);
                caps.add(cap);
                far.add(new NVector(-cap[0], -cap[1], -cap[2]));
                return;
            }
            if (level > 64) throw new IllegalStateException("A piece of the buffer does not split into hemispheres");
            // cut along the chord from c[0] to a vertex k near the middle that is not c[0] or its antipode
            for (int step = 0; step < m - 1; step++) {
                int k = m / 2 + ((step & 1) == 0 ? step / 2 : -(step + 1) / 2);
                if (k < 1 || k > m - 1) continue;
                if (EllipsoidPredicates.antipodal(c[0], c[k])) continue;
                boolean same = EllipsoidPredicates.samePosition(c[0], c[k]);
                NVector[] first = new NVector[k + (same ? 1 : 2)];
                System.arraycopy(c, 0, first, 0, k + 1);
                first[first.length - 1] = c[0];
                NVector[] second = new NVector[m - k + (same ? 1 : 2)];
                System.arraycopy(c, k, second, 0, m - k + 1);
                second[second.length - 1] = c[k];
                add(first, level + 1);
                add(second, level + 1);
                return;
            }
            throw new IllegalStateException("A piece of the buffer does not split into hemispheres");
        }

        // the centre and the cosine bound of the cap of a chain, or null if it is not within a hemisphere of its
        // centre by the margin
        private static double[] cap(NVector[] c) {
            double x = 0, y = 0, z = 0;
            double[][] units = new double[c.length - 1][];
            for (int j = 0; j + 1 < c.length; j++) {
                units[j] = BoxTree.unit(c[j]);
                x += units[j][0];
                y += units[j][1];
                z += units[j][2];
            }
            double r = Math.sqrt(x * x + y * y + z * z);
            if (!(r > 1e-6)) return null;
            double[] centre = {x / r, y / r, z / r};
            double min = 1;
            for (double[] u : units) min = Math.min(min, dot(u, centre));
            if (!(min > MARGIN)) return null;
            return new double[]{centre[0], centre[1], centre[2], min - MARGIN};
        }

        // the sum of the counts of the parts from index first to index last (exclusive) at r
        private int count(NVector r, int first, int last) {
            double[] u = BoxTree.unit(r);
            int total = 0;
            for (int i = first; i < last; i++) {
                double[] cap = caps.get(i);
                if (dot(u, cap) < cap[3]) continue;      // outside the cap of the part
                NVector[] c = parts.get(i);
                NVector from = far.get(i);
                if (dot(u, cap) > 1 - 1e-6) {
                    // the walk must not start at the antipode of r: another position outside the hemisphere
                    int axis = Math.abs(cap[0]) < 0.6 ? 0 : 1;
                    double[] v = {-cap[0], -cap[1], -cap[2]};
                    v[axis] += 0.01;
                    from = new NVector(v[0], v[1], v[2]);
                }
                for (int j = 0; j + 1 < c.length; j++) total += Walks.crossing(from, r, c[j], c[j + 1]);
            }
            return total;
        }
    }
}
