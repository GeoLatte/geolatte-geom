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
import org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates;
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
     * @throws IllegalArgumentException if the distance is NaN, or larger than 5 000 km in absolute value; if the
     *                                  unit of the CRS is not the degree, or a coordinate is invalid; or if the
     *                                  buffer is the whole ellipsoid
     */
    public static <P extends Position> Geometry<P> buffer(Geometry<P> geometry, double distance,
                                                          BufferParameters parameters, EarthModel model) {
        Objects.requireNonNull(geometry);
        Objects.requireNonNull(parameters);
        Objects.requireNonNull(model);
        if (!(Math.abs(distance) <= GeographicOffsets.MAX_DISTANCE)) {
            throw new IllegalArgumentException("The buffer distance must be at most "
                    + GeographicOffsets.MAX_DISTANCE + " m in absolute value: " + distance);
        }
        Frame frame = Frame.forTopology(geometry);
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
        // with round joins, the input is simplified with tolerance h; a chord that cut off vertices on the side away
        // from the buffer is offset by r - h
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
                            depth[t] = s.left[t] ? shallow : r;
                            // arc m + t runs back along chord m - 1 - t
                            depth[m + t] = s.right[m - 1 - t] ? shallow : r;
                        }
                        offset.line(select(vs, s.kept), depth);
                    }
                    addCurves(curves, unions, offset, 1);
                }
            }
            for (NVector p : elements.points) add(curves, offset.point(p), 1);
        }
        List<NVector[]> pieces = offset.pieces();
        PieceCounter counter = new PieceCounter(pieces);
        GeographicElements input = elements;
        return GeographicElements.curves(curves, x -> {
            int depth = counter.count(x);
            for (GeographicElements u : unions) depth += GeographicOverlayGraph.depthAt(u, x);
            return GeographicOverlayGraph.depthAt(input, x) + sign * depth;
        }, pieces);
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
                        counter::count, c.pieces)));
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
            // arc i is chord i, or chord n - 2 - i backwards; the buffer is on the right of the path, so the offset
            // distance is reduced if the chord cut off vertices on the left of the path
            depth[i] = reverse ? (simplified.right[Math.floorMod(n - 2 - i, n)] ? shallow : r)
                    : (simplified.left[i] ? shallow : r);
        }
        offset.path(path, n, -1, -1, depth);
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
     * The winding numbers of the pieces at a position, summed: for each piece, the number of times a walk from the
     * antipode of its first position to the position enters the piece, minus the times it leaves it. A piece lies
     * within a hemisphere around its first position, so this is its winding number, 0 far from it.
     */
    private static final class PieceCounter {
        private final List<NVector[]> pieces;
        private final BoxTree tree;

        PieceCounter(List<NVector[]> pieces) {
            this.pieces = pieces;
            double[] boxes = new double[6 * pieces.size()];
            double[] box = new double[6];
            for (int i = 0; i < pieces.size(); i++) {
                NVector[] c = pieces.get(i);
                for (int j = 0; j + 1 < c.length; j++) {
                    BoxTree.edgeBox(c[j], c[j + 1], box, 0);
                    for (int t = 0; t < 3; t++) {
                        boxes[6 * i + t] = j == 0 ? box[t] : Math.min(boxes[6 * i + t], box[t]);
                        boxes[6 * i + 3 + t] = j == 0 ? box[3 + t] : Math.max(boxes[6 * i + 3 + t], box[3 + t]);
                    }
                }
            }
            this.tree = new BoxTree(boxes);
        }

        int count(NVector r) {
            double[] box = new double[6];
            BoxTree.pointBox(r, box, 0);
            int[] total = {0};
            tree.query(box, i -> {
                NVector[] c = pieces.get(i);
                NVector far = NVector.of(c[0].getLon() + 180, -c[0].getLat());
                int w = 0;
                for (int j = 0; j + 1 < c.length; j++) w += Walks.crossing(far, r, c[j], c[j + 1]);
                total[0] += w;
            });
            return total[0];
        }
    }
}
