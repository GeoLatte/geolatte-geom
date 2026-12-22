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

package org.geolatte.geom;

import org.geolatte.geom.cga.IntersectionMatrix;
import org.geolatte.geom.cga.BufferParameters;
import org.geolatte.geom.cga.Grid;
import org.geolatte.geom.cga.geographic.GeographicArea;
import org.geolatte.geom.cga.geographic.GeographicBuffer;
import org.geolatte.geom.cga.geographic.GeographicBoundary;
import org.geolatte.geom.cga.geographic.GeographicConvexHull;
import org.geolatte.geom.cga.geographic.GeographicPointOnSurface;
import org.geolatte.geom.cga.geographic.GeographicDistance;
import org.geolatte.geom.cga.geographic.GeographicOverlay;
import org.geolatte.geom.cga.geographic.GeographicRelate;
import org.geolatte.geom.cga.geographic.GeographicSimplicity;
import org.geolatte.geom.cga.geographic.GeographicValidity;

/**
 * The default implementation of {@code GeographicGeometryOperations}.
 *
 * <p>Edges are great elliptic arcs ({@link GeographicGeometryOperations.EdgeModel#GREAT_ELLIPTIC}), and topological
 * decisions are exact ({@link GeographicGeometryOperations.Precision#EXACT}). The measures and
 * {@code densifyGeodesic} are the default methods of the interface, computed with the vendored GeographicLib.</p>
 *
 * <p>The topological operations use the exact predicates of the ellipsoid kernel
 * ({@link org.geolatte.geom.cga.geographic.exact.EllipsoidPredicates}): {@link GeographicRelate},
 * {@link GeographicValidity}, {@link GeographicSimplicity} and {@link GeographicBoundary}. Their results are exact
 * for the given coordinates. The overlay operations ({@link GeographicOverlay}) decide exactly, and snap round
 * their results to positions with double longitudes and latitudes, or to a fixed grid of longitudes and
 * latitudes.</p>
 */
public class DefaultGeographicGeometryOperations implements GeographicGeometryOperations {

    @Override
    public EdgeModel getEdgeModel() {
        return EdgeModel.GREAT_ELLIPTIC;
    }

    @Override
    public Precision getPrecision() {
        return Precision.EXACT;
    }

    @Override
    public <P extends G2D> boolean isSimple(Geometry<P> geometry) {
        return GeographicSimplicity.isSimple(geometry);
    }

    @Override
    public <P extends G2D> boolean isValid(Geometry<P> geometry) {
        return GeographicValidity.isValid(geometry);
    }

    @Override
    public <P extends G2D> Geometry<P> boundary(Geometry<P> geometry) {
        return GeographicBoundary.of(geometry);
    }

    @Override
    public <P extends G2D> Geometry<P> convexHull(Geometry<P> geometry) {
        return GeographicConvexHull.of(geometry);
    }

    @Override
    public <P extends G2D, G extends Geometry<P> & Polygonal<P>> Point<P> pointOnSurface(G geometry) {
        return GeographicPointOnSurface.of(geometry);
    }

    @Override
    public <P extends G2D> IntersectionMatrix relate(Geometry<P> geometry, Geometry<P> other) {
        checkSameCrs(geometry, other);
        return GeographicRelate.relate(geometry, other);
    }

    @Override
    public <P extends G2D> boolean intersects(Geometry<P> geometry, Geometry<P> other) {
        return relate(geometry, other).isIntersects();
    }

    @Override
    public <P extends G2D> boolean touches(Geometry<P> geometry, Geometry<P> other) {
        return relate(geometry, other).isTouches();
    }

    @Override
    public <P extends G2D> boolean crosses(Geometry<P> geometry, Geometry<P> other) {
        return relate(geometry, other).isCrosses();
    }

    @Override
    public <P extends G2D> boolean contains(Geometry<P> geometry, Geometry<P> other) {
        return relate(geometry, other).isContains();
    }

    @Override
    public <P extends G2D> boolean overlaps(Geometry<P> geometry, Geometry<P> other) {
        return relate(geometry, other).isOverlaps();
    }

    @Override
    public <P extends G2D> boolean within(Geometry<P> geometry, Geometry<P> other) {
        return relate(geometry, other).isWithin();
    }

    @Override
    public <P extends G2D> boolean disjoint(Geometry<P> geometry, Geometry<P> other) {
        return relate(geometry, other).isDisjoint();
    }

    @Override
    public <P extends G2D> boolean equalsTopologically(Geometry<P> geometry, Geometry<P> other) {
        return relate(geometry, other).isEquals();
    }

    @Override
    public <P extends G2D> boolean covers(Geometry<P> geometry, Geometry<P> other) {
        return relate(geometry, other).isCovers();
    }

    @Override
    public <P extends G2D> boolean coveredBy(Geometry<P> geometry, Geometry<P> other) {
        return relate(geometry, other).isCoveredBy();
    }

    @Override
    public <P extends G2D, G extends Geometry<P> & Polygonal<P>> double area(G geometry, EarthModel model) {
        return GeographicArea.of(geometry, model);
    }

    @Override
    public <P extends G2D> double distance(Geometry<P> geometry, Geometry<P> other, EarthModel model) {
        checkSameCrs(geometry, other);
        return GeographicDistance.of(geometry, other, model);
    }

    @Override
    public <P extends G2D> Geometry<P> intersection(Geometry<P> geometry, Geometry<P> other) {
        checkSameCrs(geometry, other);
        return GeographicOverlay.intersection(geometry, other);
    }

    @Override
    public <P extends G2D> Geometry<P> union(Geometry<P> geometry, Geometry<P> other) {
        checkSameCrs(geometry, other);
        return GeographicOverlay.union(geometry, other);
    }

    @Override
    public <P extends G2D> Geometry<P> difference(Geometry<P> geometry, Geometry<P> other) {
        checkSameCrs(geometry, other);
        return GeographicOverlay.difference(geometry, other);
    }

    @Override
    public <P extends G2D> Geometry<P> symmetricDifference(Geometry<P> geometry, Geometry<P> other) {
        checkSameCrs(geometry, other);
        return GeographicOverlay.symDifference(geometry, other);
    }

    @Override
    public <P extends G2D> Geometry<P> unaryUnion(Geometry<P> geometry) {
        return GeographicOverlay.unaryUnion(geometry);
    }

    @Override
    public <P extends G2D> Geometry<P> complement(Geometry<P> geometry) {
        return GeographicOverlay.complement(geometry);
    }

    @Override
    public <P extends G2D> Geometry<P> intersection(Geometry<P> geometry, Geometry<P> other, Grid grid) {
        checkSameCrs(geometry, other);
        return GeographicOverlay.intersection(geometry, other, grid);
    }

    @Override
    public <P extends G2D> Geometry<P> union(Geometry<P> geometry, Geometry<P> other, Grid grid) {
        checkSameCrs(geometry, other);
        return GeographicOverlay.union(geometry, other, grid);
    }

    @Override
    public <P extends G2D> Geometry<P> difference(Geometry<P> geometry, Geometry<P> other, Grid grid) {
        checkSameCrs(geometry, other);
        return GeographicOverlay.difference(geometry, other, grid);
    }

    @Override
    public <P extends G2D> Geometry<P> symmetricDifference(Geometry<P> geometry, Geometry<P> other, Grid grid) {
        checkSameCrs(geometry, other);
        return GeographicOverlay.symDifference(geometry, other, grid);
    }

    @Override
    public <P extends G2D> Geometry<P> unaryUnion(Geometry<P> geometry, Grid grid) {
        return GeographicOverlay.unaryUnion(geometry, grid);
    }

    @Override
    public <P extends G2D> Geometry<P> complement(Geometry<P> geometry, Grid grid) {
        return GeographicOverlay.complement(geometry, grid);
    }

    @Override
    public <P extends G2D> Geometry<P> reducePrecision(Geometry<P> geometry, Grid grid) {
        return GeographicOverlay.reducePrecision(geometry, grid);
    }

    @Override
    public <P extends G2D> Geometry<P> buffer(Geometry<P> geometry, double distance, BufferParameters parameters,
                                              EarthModel model) {
        return GeographicBuffer.buffer(geometry, distance, parameters, model);
    }

    @Override
    public <P extends G2D> Geometry<P> buffer(Geometry<P> geometry, double distance, BufferParameters parameters,
                                              EarthModel model, Grid grid) {
        return GeographicBuffer.buffer(geometry, distance, parameters, model, grid);
    }

    private static void checkSameCrs(Geometry<?> geometry, Geometry<?> other) {
        if (!geometry.getCoordinateReferenceSystem().equals(other.getCoordinateReferenceSystem())) {
            throw new IllegalArgumentException("Geometries have different CRS's");
        }
    }
}
