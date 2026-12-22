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

import org.geolatte.geom.cga.BufferParameters;
import org.geolatte.geom.cga.Grid;
import org.geolatte.geom.cga.IntersectionMatrix;
import org.geolatte.geom.cga.Reverse;
import org.geolatte.geom.cga.geographic.GeodesicDensifier;
import org.geolatte.geom.cga.geographic.GeodesicMeasures;
import org.geolatte.geom.cga.geographic.PostGisOrientation;

import java.util.Objects;

/**
 * Defines operations on {@code Geometry}s with geographic (longitude/latitude) coordinate reference systems.
 *
 * <h2>Semantics</h2>
 *
 * <ul>
 *   <li><b>The surface</b> is the ellipsoid of the CRS's datum. A CRS without a datum uses the WGS 84 ellipsoid.
 *   Coordinates in another angular unit than the degree are converted with the unit's conversion factor. Heights
 *   and measures (Z and M) play no role in the decisions; the overlay operations carry them to their result.</li>
 *   <li><b>Edges.</b> How an edge between two vertices is interpreted is a property of the implementation,
 *   {@link #getEdgeModel()}. The default implementation interprets an edge as the shorter great elliptic arc
 *   between its vertices: the section of the ellipsoid by the plane through its centre and the two vertices (as
 *   SQL Server's {@code geography} type does). Data whose edges are meant as geodesics can be densified first with
 *   {@link #densifyGeodesic(Geometry, double)}.</li>
 *   <li><b>Measures</b> are in metres and square metres. The length of an edge is the length of the geodesic between
 *   its vertices, computed with GeographicLib to within 15 nm. This is also the length of the edge in the
 *   great elliptic model, to within a relative 2&middot;10<sup>&minus;8</sup> for edges up to 1 000 km (the great
 *   elliptic arc is at most 1.8 cm longer than the geodesic for a 1 000 km edge on WGS 84; see
 *   {@code docs/geographic-measures.md}). With {@link EarthModel#SPHERE} the measures are computed on a sphere
 *   instead.</li>
 *   <li><b>Empty geometries.</b> The length and area of an empty geometry are 0; its perimeter, and the distance
 *   to or from it, are NaN.</li>
 *   <li><b>Invalid coordinates.</b> A latitude outside [&minus;90&deg;, 90&deg;], or a coordinate that is NaN or
 *   infinite, makes a measure throw an {@code IllegalArgumentException}. Longitudes outside [&minus;180&deg;,
 *   180&deg;] wrap around.</li>
 *   <li><b>Polygons</b> follow the orientation rule: the interior lies to the left of each ring, so the exterior
 *   ring is counterclockwise and the holes are clockwise, seen from outside the ellipsoid. A polygon may be larger
 *   than a hemisphere; a clockwise exterior ring encloses the complement of the region that it bounds
 *   counterclockwise. Data that follows the PostGIS convention (the smaller region, whatever the orientation) can be
 *   converted with {@link #fromPostGisOrientation(Geometry)}.</li>
 *   <li><b>Topological operations</b> (the predicates, {@code relate}, {@code isSimple}, {@code isValid},
 *   {@code boundary}, the overlay operations, {@code convexHull}, {@code pointOnSurface}, and the distance between geometries other than two points) require a CRS whose unit is the degree: converting another angular unit is not exact, and
 *   would move the vertices. Two positions are the same if their surface normals have the same direction: the poles
 *   at any longitude, and the longitudes &minus;180 and 180. Consecutive positions must not be antipodal (the edge
 *   between them is not defined); an {@code IllegalArgumentException} is thrown otherwise. The predicates have union
 *   semantics, as for the projected operations: a geometry is the union of its elements, and line boundaries follow
 *   the Mod-2 rule. The individual polygons must be valid.</li>
 *   <li><b>Different CRSs.</b> Operations on two geometries throw an {@code IllegalArgumentException} if their
 *   coordinate reference systems differ.</li>
 * </ul>
 *
 * <p>The measures, {@code densifyGeodesic}, {@code reverse} and {@code fromPostGisOrientation} have default
 * implementations, shared by all implementations of this interface.</p>
 */
public interface GeographicGeometryOperations {

    /**
     * The default implementation of this interface.
     */
    GeographicGeometryOperations Default = new DefaultGeographicGeometryOperations();

    /**
     * The model of the earth for measures.
     */
    enum EarthModel {
        /**
         * The ellipsoid of the CRS: geodesic distances computed with GeographicLib.
         */
        SPHEROID,
        /**
         * A sphere with the mean radius (2a + b)/3 of the CRS's ellipsoid (6 371 008.77 m for WGS 84), as PostGIS
         * uses with {@code use_spheroid = false}. The geodetic latitude is used as the latitude on the sphere, so
         * the distance between two points is the mean radius times the angle between their surface normals.
         */
        SPHERE
    }

    /**
     * How an implementation interprets an edge between two vertices.
     */
    enum EdgeModel {
        /**
         * The shorter great elliptic arc: the section of the ellipsoid by the plane through its centre and the two
         * vertices. All topological decisions on such edges can be made exactly.
         */
        GREAT_ELLIPTIC,
        /**
         * The geodesic (the shortest path on the ellipsoid) between the two vertices.
         */
        GEODESIC
    }

    /**
     * How precisely an implementation makes its topological decisions.
     */
    final class Precision {

        /**
         * Topological decisions (predicates, and the decisions inside constructions) are exact for the edge model;
         * the constructions state their own bounds on how far constructed vertices move.
         */
        public static final Precision EXACT = new Precision(0);

        private final double tolerance;

        private Precision(double tolerance) {
            this.tolerance = tolerance;
        }

        /**
         * Returns the precision of an implementation that makes its decisions with a tolerance: configurations
         * whose features are more than the tolerance apart are decided correctly.
         *
         * @param tolerance the tolerance in metres, positive and finite
         * @return the precision
         */
        public static Precision tolerance(double tolerance) {
            if (!(tolerance > 0 && tolerance < Double.POSITIVE_INFINITY)) {
                throw new IllegalArgumentException("Tolerance must be positive and finite: " + tolerance);
            }
            return new Precision(tolerance);
        }

        /**
         * @return true if the topological decisions are exact
         */
        public boolean isExact() {
            return tolerance == 0;
        }

        /**
         * @return the tolerance in metres; 0 if the decisions are exact
         */
        public double getTolerance() {
            return tolerance;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Precision && Double.compare(tolerance, ((Precision) o).tolerance) == 0;
        }

        @Override
        public int hashCode() {
            return Double.hashCode(tolerance);
        }

        @Override
        public String toString() {
            return isExact() ? "Precision[exact]" : "Precision[tolerance=" + tolerance + " m]";
        }
    }

    /**
     * @return how this implementation interprets an edge between two vertices
     */
    EdgeModel getEdgeModel();

    /**
     * @return how precisely this implementation makes its topological decisions
     */
    Precision getPrecision();

    /**
     * Calculates the length of the specified {@code Geometry} on the ellipsoid: the sum of the geodesic distances
     * between consecutive vertices.
     *
     * @param geometry the Geometry
     * @return the length in metres; 0 if the geometry is empty
     * @throws IllegalArgumentException if a coordinate is invalid (see the class documentation)
     */
    default <P extends G2D, G extends Geometry<P> & Linear<P>> double length(final G geometry) {
        return length(geometry, EarthModel.SPHEROID);
    }

    /**
     * Calculates the length of the specified {@code Geometry} with the specified model of the earth.
     *
     * @param geometry the Geometry
     * @param model the model of the earth
     * @return the length in metres; 0 if the geometry is empty
     * @throws IllegalArgumentException if a coordinate is invalid (see the class documentation)
     */
    default <P extends G2D, G extends Geometry<P> & Linear<P>> double length(final G geometry,
                                                                           final EarthModel model) {
        return GeodesicMeasures.length(geometry, model);
    }

    /**
     * Calculates the perimeter of the specified {@code Geometry} on the ellipsoid: the sum of the lengths of all
     * rings of its polygons.
     *
     * @param geometry the Geometry
     * @return the perimeter in metres, or NaN if the geometry is empty
     * @throws IllegalArgumentException if a coordinate is invalid (see the class documentation)
     */
    default <P extends G2D, G extends Geometry<P> & Polygonal<P>> double perimeter(final G geometry) {
        return perimeter(geometry, EarthModel.SPHEROID);
    }

    /**
     * Calculates the perimeter of the specified {@code Geometry} with the specified model of the earth.
     *
     * @param geometry the Geometry
     * @param model the model of the earth
     * @return the perimeter in metres, or NaN if the geometry is empty
     * @throws IllegalArgumentException if a coordinate is invalid (see the class documentation)
     */
    default <P extends G2D, G extends Geometry<P> & Polygonal<P>> double perimeter(final G geometry,
                                                                                 final EarthModel model) {
        return geometry.isEmpty() ? Double.NaN : GeodesicMeasures.length(geometry, model);
    }

    /**
     * Calculates the area of the specified {@code Geometry} on the ellipsoid: for each polygon, the area of the region
     * to the left of all its rings, bounded by edges in the edge model of this implementation; summed over the
     * polygons of a multipolygon.
     *
     * @param geometry the Geometry
     * @return the area in square metres; 0 if the geometry is empty
     * @throws IllegalArgumentException if a coordinate is invalid (see the class documentation)
     */
    default <P extends G2D, G extends Geometry<P> & Polygonal<P>> double area(final G geometry) {
        return area(geometry, EarthModel.SPHEROID);
    }

    /**
     * Calculates the area of the specified {@code Geometry} with the specified model of the earth.
     *
     * <p>The default implementation computes the area of polygons with great elliptic edges exactly up to rounding
     * ({@link org.geolatte.geom.cga.geographic.GeographicArea}): its error is at most about 10<sup>&minus;8</sup> m
     * times the perimeter, plus a relative 10<sup>&minus;15</sup>, and measures about a tenth of that.</p>
     *
     * @param geometry the Geometry
     * @param model the model of the earth
     * @return the area in square metres; 0 if the geometry is empty
     * @throws IllegalArgumentException if a coordinate is invalid (see the class documentation)
     */
    <P extends G2D, G extends Geometry<P> & Polygonal<P>> double area(final G geometry, final EarthModel model);

    /**
     * Calculates the shortest distance on the ellipsoid between a point of one geometry and a point of the other:
     * 0 if they intersect.
     *
     * @param geometry the first geometry
     * @param other the second geometry
     * @return the distance in metres, or NaN if a geometry is empty
     * @throws IllegalArgumentException if the geometries have different coordinate reference systems, or a
     *                                  coordinate is invalid; unless both are points, if the unit of the CRS is
     *                                  not the degree (see the class documentation)
     */
    default <P extends G2D> double distance(final Geometry<P> geometry, final Geometry<P> other) {
        return distance(geometry, other, EarthModel.SPHEROID);
    }

    /**
     * Calculates the shortest distance between a point of one geometry and a point of the other with the specified
     * model of the earth: 0 if they intersect.
     *
     * <p>The default implementation ({@link org.geolatte.geom.cga.geographic.GeographicDistance}) decides
     * intersection exactly. On the sphere the distance is a closed form; on the ellipsoid it is found by a certified
     * search, to within 1 &micro;m or a relative 10<sup>&minus;9</sup>, whichever is larger, plus the 15 nm of the
     * geodesic computation.</p>
     *
     * @param geometry the first geometry
     * @param other the second geometry
     * @param model the model of the earth
     * @return the distance in metres, or NaN if a geometry is empty
     * @throws IllegalArgumentException if the geometries have different coordinate reference systems, or a
     *                                  coordinate is invalid; unless both are points, if the unit of the CRS is
     *                                  not the degree (see the class documentation)
     */
    <P extends G2D> double distance(final Geometry<P> geometry, final Geometry<P> other, final EarthModel model);

    /**
     * Calculates the geodesic distance between two points on the ellipsoid.
     *
     * @param point the first point
     * @param other the second point
     * @return the distance in metres, or NaN if a point is empty
     * @throws IllegalArgumentException if the points have different coordinate reference systems, or a coordinate
     *                                  is invalid (see the class documentation)
     */
    default <P extends G2D> double distance(final Point<P> point, final Point<P> other) {
        return distance(point, other, EarthModel.SPHEROID);
    }

    /**
     * Calculates the distance between two points with the specified model of the earth.
     *
     * @param point the first point
     * @param other the second point
     * @param model the model of the earth
     * @return the distance in metres, or NaN if a point is empty
     * @throws IllegalArgumentException if the points have different coordinate reference systems, or a coordinate
     *                                  is invalid (see the class documentation)
     */
    default <P extends G2D> double distance(final Point<P> point, final Point<P> other, final EarthModel model) {
        if (!point.getCoordinateReferenceSystem().equals(other.getCoordinateReferenceSystem())) {
            throw new IllegalArgumentException("Geometries have different CRS's");
        }
        return GeodesicMeasures.distance(point, other, model);
    }

    /**
     * Inserts vertices along the geodesics between consecutive vertices, so that every edge of the result, taken as
     * a great elliptic arc, lies within {@code maxDeviation} of the geodesic between the original vertices.
     *
     * <p>Use this for data whose edges are meant as geodesics, before operations that interpret edges as great
     * elliptic arcs. The inserted vertices are equally spaced along each geodesic; their heights and measures (Z and
     * M) are interpolated linearly along it. The original vertices are kept unchanged, and edges that are short
     * enough are left as they are. The bound on the deviation is derived in {@code docs/geographic-measures.md}: an
     * edge of length s deviates at most (e&sup2;a&sup2;/2b)(sec(s/2b) &minus; 1) from the geodesic, which is 0.66 m for
     * 100 km and 6.6 mm for 10 km on WGS 84 (see {@link GeodesicDensifier}).</p>
     *
     * @param geometry the Geometry
     * @param maxDeviation the maximum deviation in metres; at least 10<sup>&minus;6</sup> (1 &micro;m)
     * @return a geometry of the same type and coordinate reference system, with the inserted vertices
     * @throws IllegalArgumentException if {@code maxDeviation} is less than 1 &micro;m or not finite, or a coordinate
     *                                  is invalid (see the class documentation)
     */
    default <P extends G2D, G extends Geometry<P>> G densifyGeodesic(final G geometry, final double maxDeviation) {
        Objects.requireNonNull(geometry);
        return GeodesicDensifier.densify(geometry, maxDeviation);
    }

    /**
     * Tests whether the {@code Geometry} is simple: it does not pass through the same position twice, apart from the
     * endpoints of a closed line string (see {@link org.geolatte.geom.cga.geographic.GeographicSimplicity}).
     *
     * @param geometry the Geometry
     * @return true if the geometry is simple
     * @throws IllegalArgumentException for an invalid coordinate or a CRS that is not in degrees
     */
    <P extends G2D> boolean isSimple(final Geometry<P> geometry);

    /**
     * Tests whether the {@code Geometry} is valid, with the orientation rule (see
     * {@link org.geolatte.geom.cga.geographic.GeographicValidity}).
     *
     * @param geometry the Geometry
     * @return true if the geometry is valid
     * @throws IllegalArgumentException if the CRS is not in degrees
     */
    <P extends G2D> boolean isValid(final Geometry<P> geometry);

    /**
     * Returns the boundary of the {@code Geometry}: the rings of a polygon, the Mod-2 endpoints of lines, and an empty
     * geometry for points (see {@link org.geolatte.geom.cga.geographic.GeographicBoundary}).
     *
     * @param geometry the Geometry
     * @return the boundary
     * @throws IllegalArgumentException for an invalid coordinate, a CRS that is not in degrees, or a
     *                                  {@code GeometryCollection} that is not a multipoint, multi line string or
     *                                  multipolygon
     */
    <P extends G2D> Geometry<P> boundary(final Geometry<P> geometry);

    /**
     * Returns the convex hull of the {@code Geometry} (see
     * {@link org.geolatte.geom.cga.geographic.GeographicConvexHull}). A region is convex if it contains, with any two
     * of its points, the edge between them; with great elliptic edges, these are the regions whose central
     * (gnomonic) projection is convex. The hull is exact: its vertices are positions of the geometry. It is an empty
     * {@code GeometryCollection} for an empty geometry, a {@code Point} or a {@code LineString} if the positions are
     * one position or lie on one great ellipse, and a counterclockwise {@code Polygon} otherwise.
     *
     * <p>The hull is only defined if the geometry lies within an open hemisphere; otherwise the smallest convex set
     * that contains it is the whole ellipsoid. This includes positions that are antipodal, positions spread around a
     * great ellipse, and polygons larger than a hemisphere.</p>
     *
     * @param geometry the Geometry
     * @return the convex hull
     * @throws IllegalArgumentException if the CRS is not in degrees, a coordinate is invalid, or the geometry does not
     *                                  lie within an open hemisphere, so that its hull is the whole ellipsoid
     */
    <P extends G2D> Geometry<P> convexHull(final Geometry<P> geometry);

    /**
     * Calculates a point that is guaranteed to lie in the interior of the specified {@code Geometry}
     * ({@code ST_PointOnSurface}; see {@link org.geolatte.geom.cga.geographic.GeographicPointOnSurface}). It is
     * found near the middle of a polygon, on a great ellipse through it, and whether it lies in the interior is
     * decided exactly. This also holds for polygons that contain a pole, cross the antimeridian or are larger than a
     * hemisphere. Only for an extremely thin polygon, where no interior point is found, it returns a vertex. The
     * point has the coordinate reference system of the geometry, with NaN for the coordinates other than the
     * longitude and latitude.
     *
     * @param geometry the Geometry
     * @return a point in the interior of the specified Geometry, or an empty point if it is empty
     * @throws IllegalArgumentException if the CRS is not in degrees, or a coordinate is invalid
     */
    <P extends G2D, G extends Geometry<P> & Polygonal<P>> Point<P> pointOnSurface(final G geometry);

    /**
     * Returns the {@code Geometry} with its positions in reverse order. Note that, by the orientation rule, the
     * reverse of a polygon is a different polygon. For a polygon with a single ring it is the closure of its
     * complement. For a polygon with holes it is not: that complement consists of the outside of the exterior ring
     * and of each hole, and is not a polygon ({@link #complement(Geometry)} computes it); the reverse of such a
     * polygon is not valid.
     *
     * @param geometry the Geometry
     * @return a geometry of the same type and coordinate reference system
     */
    default <P extends G2D, G extends Geometry<P>> G reverse(final G geometry) {
        return Reverse.of(geometry);
    }

    /**
     * Orients the rings of the polygons of the {@code Geometry} as PostGIS {@code geography} interprets them: the
     * interior of each ring is the smaller of the two regions it bounds (see
     * {@link org.geolatte.geom.cga.geographic.PostGisOrientation}). Rings that already have this orientation are
     * kept.
     *
     * @param geometry the Geometry
     * @return a geometry of the same type and coordinate reference system
     * @throws IllegalArgumentException if a coordinate of a ring is invalid
     */
    default <P extends G2D, G extends Geometry<P>> G fromPostGisOrientation(final G geometry) {
        return PostGisOrientation.apply(geometry);
    }

    /**
     * Computes the DE-9IM intersection matrix of two geometries (see
     * {@link org.geolatte.geom.cga.geographic.GeographicRelate}).
     *
     * @param geometry the first Geometry
     * @param other the second Geometry
     * @return the intersection matrix
     * @throws IllegalArgumentException if the geometries have different CRSs, or for an invalid coordinate or a CRS
     *                                  that is not in degrees
     */
    <P extends G2D> IntersectionMatrix relate(final Geometry<P> geometry, final Geometry<P> other);

    /**
     * Tests whether the intersection matrix of two geometries matches a DE-9IM pattern.
     *
     * @param geometry the first Geometry
     * @param other the second Geometry
     * @param matrix the pattern, see {@link IntersectionMatrix#matches(String)}
     * @return true if the matrix matches the pattern
     * @throws IllegalArgumentException as {@link #relate(Geometry, Geometry)}
     */
    default <P extends G2D> boolean relates(final Geometry<P> geometry, final Geometry<P> other,
                                            final String matrix) {
        return relate(geometry, other).matches(matrix);
    }

    /**
     * @return true if the geometries have at least one point in common
     * @throws IllegalArgumentException as {@link #relate(Geometry, Geometry)}
     */
    <P extends G2D> boolean intersects(final Geometry<P> geometry, final Geometry<P> other);

    /**
     * @return true if the geometries have a point in common, but their interiors do not intersect
     * @throws IllegalArgumentException as {@link #relate(Geometry, Geometry)}
     */
    <P extends G2D> boolean touches(final Geometry<P> geometry, final Geometry<P> other);

    /**
     * @return true if the geometries cross (see {@link IntersectionMatrix#isCrosses()})
     * @throws IllegalArgumentException as {@link #relate(Geometry, Geometry)}
     */
    <P extends G2D> boolean crosses(final Geometry<P> geometry, final Geometry<P> other);

    /**
     * @return true if no point of the other geometry lies in the exterior of the geometry, and their interiors
     * intersect
     * @throws IllegalArgumentException as {@link #relate(Geometry, Geometry)}
     */
    <P extends G2D> boolean contains(final Geometry<P> geometry, final Geometry<P> other);

    /**
     * @return true if the geometries have the same dimension, their interiors intersect, and each has a point outside
     * the other
     * @throws IllegalArgumentException as {@link #relate(Geometry, Geometry)}
     */
    <P extends G2D> boolean overlaps(final Geometry<P> geometry, final Geometry<P> other);

    /**
     * @return true if the other geometry contains the geometry
     * @throws IllegalArgumentException as {@link #relate(Geometry, Geometry)}
     */
    <P extends G2D> boolean within(final Geometry<P> geometry, final Geometry<P> other);

    /**
     * @return true if the geometries have no point in common
     * @throws IllegalArgumentException as {@link #relate(Geometry, Geometry)}
     */
    <P extends G2D> boolean disjoint(final Geometry<P> geometry, final Geometry<P> other);

    /**
     * @return true if the geometries are the same point set; two empty geometries are equal
     * @throws IllegalArgumentException as {@link #relate(Geometry, Geometry)}
     */
    <P extends G2D> boolean equalsTopologically(final Geometry<P> geometry, final Geometry<P> other);

    /**
     * @return true if no point of the other geometry lies in the exterior of the geometry
     * @throws IllegalArgumentException as {@link #relate(Geometry, Geometry)}
     */
    <P extends G2D> boolean covers(final Geometry<P> geometry, final Geometry<P> other);

    /**
     * @return true if the other geometry covers the geometry
     * @throws IllegalArgumentException as {@link #relate(Geometry, Geometry)}
     */
    <P extends G2D> boolean coveredBy(final Geometry<P> geometry, final Geometry<P> other);

    /**
     * Computes the point set intersection of two geometries.
     *
     * <p>The overlay operations ({@code intersection}, {@code union}, {@code difference}, {@code symmetricDifference},
     * {@code unaryUnion} and {@code complement}) of {@link DefaultGeographicGeometryOperations} decide exactly, on the operands as
     * given, and snap round the result to positions with double longitudes and latitudes (see
     * {@link org.geolatte.geom.cga.geographic.GeographicOverlay}): the result is valid, input vertices do not move,
     * and its boundary, lines and points lie within 1.1&middot;10<sup>&minus;15</sup> rad (7 nm) of those of the
     * exact result. Operands that are disjoint have an empty intersection, however close they are, and geometry
     * that is not part of the result leaves no trace in it. Parts of the result itself that are within 6.4 nm of
     * each other without touching can be joined by the rounding, and thinner parts can vanish. The results are
     * closed point sets. The result may
     * mix dimensions (as a {@code GeometryCollection}), and the operands may be collections (with union semantics).
     * Polygons of the result follow the orientation rule, and may be larger than a hemisphere; the exterior ring of
     * each is its ring with the largest region on its right (for a polygon within a hemisphere: its outer
     * boundary). Each overlay operation has an overload that rounds the result to a fixed grid of longitudes and
     * latitudes ({@link #intersection(Geometry, Geometry, org.geolatte.geom.cga.Grid)}).</p>
     *
     * @param geometry the first Geometry
     * @param other the second Geometry
     * @return the points common to both geometries
     * @throws IllegalArgumentException as {@link #relate(Geometry, Geometry)}, or if the result is the whole
     *                                  ellipsoid, which a {@code Polygon} cannot represent
     */
    <P extends G2D> Geometry<P> intersection(final Geometry<P> geometry, final Geometry<P> other);

    /**
     * Computes the point set union of two geometries.
     *
     * @param geometry the first Geometry
     * @param other the second Geometry
     * @return the points of either geometry
     * @throws IllegalArgumentException as {@link #intersection(Geometry, Geometry)}
     * @see #intersection(Geometry, Geometry)
     */
    <P extends G2D> Geometry<P> union(final Geometry<P> geometry, final Geometry<P> other);

    /**
     * Computes the point set difference of two geometries.
     *
     * @param geometry the first Geometry
     * @param other the second Geometry
     * @return the points of the first geometry that are not points of the second
     * @throws IllegalArgumentException as {@link #intersection(Geometry, Geometry)}
     * @see #intersection(Geometry, Geometry)
     */
    <P extends G2D> Geometry<P> difference(final Geometry<P> geometry, final Geometry<P> other);

    /**
     * Computes the point set symmetric difference of two geometries.
     *
     * @param geometry the first Geometry
     * @param other the second Geometry
     * @return the points of exactly one of the geometries
     * @throws IllegalArgumentException as {@link #intersection(Geometry, Geometry)}
     * @see #intersection(Geometry, Geometry)
     */
    <P extends G2D> Geometry<P> symmetricDifference(final Geometry<P> geometry, final Geometry<P> other);

    /**
     * Computes the point set union of the elements of a geometry: the members of a {@code GeometryCollection} or a
     * multi-geometry, which may overlap, are merged into a valid geometry.
     *
     * @param geometry the Geometry
     * @return the union of its elements
     * @throws IllegalArgumentException as {@link #intersection(Geometry, Geometry)}
     * @see #intersection(Geometry, Geometry)
     */
    <P extends G2D> Geometry<P> unaryUnion(final Geometry<P> geometry);

    /**
     * Computes the complement of a geometry: the closure of the points of the ellipsoid that are not in it, which
     * is the ellipsoid minus the interior of its polygons. Lines and points do not change it. The complement of a
     * polygon with a single ring is its {@link #reverse}; that of a polygon with holes is a multipolygon of the
     * outside of its exterior ring and of each hole. The members of a collection may overlap.
     *
     * @param geometry the Geometry
     * @return a Polygon or MultiPolygon; empty if the polygons of the geometry cover the whole ellipsoid
     * @throws IllegalArgumentException as {@link #intersection(Geometry, Geometry)}, and if the geometry has no
     *                                  polygons, so that the complement is the whole ellipsoid
     * @see #intersection(Geometry, Geometry)
     */
    <P extends G2D> Geometry<P> complement(final Geometry<P> geometry);

    /**
     * Computes the point set intersection of two geometries, rounded to a grid.
     *
     * <p>{@link DefaultGeographicGeometryOperations} decides the operation exactly, as without a grid, and rounds
     * only the result (see {@link org.geolatte.geom.cga.geographic.GeographicOverlay}). On a fixed grid, whose cell
     * size g is read in degrees, every vertex of the result is a node of the grid: a vertex or point of the exact
     * result moves to the nearest vertex of the result, at most &rho; &asymp; 0.71 g degrees of arc away, and the
     * boundary, lines and points of the result lie within 1.1 &rho; of those of the exact result. The result is
     * valid; parts of it that are within &rho; of each other can be joined, and thinner parts can vanish.</p>
     *
     * @param geometry the first Geometry
     * @param other the second Geometry
     * @param grid the grid: {@link Grid#DOUBLE}, or a fixed grid in degrees such as {@code Grid.fixed("0.000001")},
     *             with a cell size between 10<sup>&minus;10</sup> and 1 that divides 90
     * @return the points common to both geometries, with the vertices on the grid
     * @throws IllegalArgumentException as {@link #intersection(Geometry, Geometry)}, if the cell size is not
     *                                  allowed, or if the operands cover the globe so densely, compared with the
     *                                  cell size, that the overlay finds no position away from them
     */
    <P extends G2D> Geometry<P> intersection(final Geometry<P> geometry, final Geometry<P> other, final Grid grid);

    /**
     * Computes the point set union of two geometries, rounded to a grid.
     *
     * @param geometry the first Geometry
     * @param other the second Geometry
     * @param grid the grid
     * @return the points of either geometry, with the vertices on the grid
     * @throws IllegalArgumentException as {@link #intersection(Geometry, Geometry, Grid)}
     * @see #intersection(Geometry, Geometry, Grid)
     */
    <P extends G2D> Geometry<P> union(final Geometry<P> geometry, final Geometry<P> other, final Grid grid);

    /**
     * Computes the point set difference of two geometries, rounded to a grid.
     *
     * @param geometry the first Geometry
     * @param other the second Geometry
     * @param grid the grid
     * @return the points of the first geometry that are not points of the second, with the vertices on the grid
     * @throws IllegalArgumentException as {@link #intersection(Geometry, Geometry, Grid)}
     * @see #intersection(Geometry, Geometry, Grid)
     */
    <P extends G2D> Geometry<P> difference(final Geometry<P> geometry, final Geometry<P> other, final Grid grid);

    /**
     * Computes the point set symmetric difference of two geometries, rounded to a grid.
     *
     * @param geometry the first Geometry
     * @param other the second Geometry
     * @param grid the grid
     * @return the points of exactly one of the geometries, with the vertices on the grid
     * @throws IllegalArgumentException as {@link #intersection(Geometry, Geometry, Grid)}
     * @see #intersection(Geometry, Geometry, Grid)
     */
    <P extends G2D> Geometry<P> symmetricDifference(final Geometry<P> geometry, final Geometry<P> other,
                                                    final Grid grid);

    /**
     * Computes the point set union of the elements of a geometry, rounded to a grid.
     *
     * @param geometry the Geometry
     * @param grid the grid
     * @return the union of its elements, with the vertices on the grid
     * @throws IllegalArgumentException as {@link #intersection(Geometry, Geometry, Grid)}
     * @see #intersection(Geometry, Geometry, Grid)
     */
    <P extends G2D> Geometry<P> unaryUnion(final Geometry<P> geometry, final Grid grid);

    /**
     * Computes the complement of a geometry, rounded to a grid.
     *
     * @param geometry the Geometry
     * @param grid the grid
     * @return the complement, as {@link #complement(Geometry)}, with the vertices on the grid
     * @throws IllegalArgumentException as {@link #complement(Geometry)} and
     *                                  {@link #intersection(Geometry, Geometry, Grid)}
     * @see #intersection(Geometry, Geometry, Grid)
     */
    <P extends G2D> Geometry<P> complement(final Geometry<P> geometry, final Grid grid);

    /**
     * Reduces the precision of a geometry to a grid: rounds it to the grid, and makes it valid. Overlapping
     * elements are merged, crossing lines are noded, and parts that collapse to a lower dimension are dropped. This
     * is the same as {@link #unaryUnion(Geometry, Grid)}.
     *
     * @param geometry the Geometry
     * @param grid the grid, such as {@code Grid.fixed("0.000001")}
     * @return the valid geometry, with the vertices on the grid
     * @throws IllegalArgumentException as {@link #intersection(Geometry, Geometry, Grid)}
     * @see #intersection(Geometry, Geometry, Grid)
     */
    <P extends G2D> Geometry<P> reducePrecision(final Geometry<P> geometry, final Grid grid);

    /**
     * Computes the buffer of a geometry with the default parameters ({@link BufferParameters#DEFAULT}) on the
     * ellipsoid.
     *
     * @see #buffer(Geometry, double, BufferParameters, EarthModel)
     */
    default <P extends G2D> Geometry<P> buffer(final Geometry<P> geometry, final double distance) {
        return buffer(geometry, distance, BufferParameters.DEFAULT, EarthModel.SPHEROID);
    }

    /**
     * Computes the buffer of a geometry with the given parameters on the ellipsoid.
     *
     * @see #buffer(Geometry, double, BufferParameters, EarthModel)
     */
    default <P extends G2D> Geometry<P> buffer(final Geometry<P> geometry, final double distance,
                                               final BufferParameters parameters) {
        return buffer(geometry, distance, parameters, EarthModel.SPHEROID);
    }

    /**
     * Computes the buffer of a geometry: for a positive distance the points within that distance of it, for a
     * negative distance the points of its polygons farther than the absolute distance from their boundary (lines and
     * points then give nothing), and for 0 the union of its polygons. The distance is the geodesic distance in metres
     * on the ellipsoid ({@link EarthModel#SPHEROID}), or the distance on the sphere ({@link EarthModel#SPHERE}).
     *
     * <p>The parameters set the style, as for the projected buffer: segments per quadrant, round, flat or square end
     * caps, round, mitre or bevel joins, the mitre limit and the simplify factor. In
     * {@link DefaultGeographicGeometryOperations} ({@link org.geolatte.geom.cga.geographic.GeographicBuffer}), the
     * round parts are chords of true geodesic circles, built slightly inside, so that with round joins and caps the
     * result lies within the distance of the geometry; it contains the points within about (1 &minus;
     * 10<sup>&minus;3</sup>) d cos(3&pi;/8q) &minus; 2h of it, with q the segments per quadrant and h the
     * simplification tolerance. The result is valid; it is decided exactly and snap rounded as the overlay
     * operations.</p>
     *
     * @param geometry the Geometry
     * @param distance the distance in metres: 0, or between 1 &micro;m and 5 000 km in absolute value
     * @param parameters the style
     * @param model the model of the earth
     * @return a Polygon or MultiPolygon, possibly empty, without Z or M
     * @throws IllegalArgumentException if the distance is NaN or too large; if the unit of the CRS is not the degree
     *                                  or a coordinate is invalid; or if the buffer is the whole ellipsoid
     */
    <P extends G2D> Geometry<P> buffer(final Geometry<P> geometry, final double distance,
                                       final BufferParameters parameters, final EarthModel model);

    /**
     * Computes the buffer of a geometry, rounded to a grid. On {@link Grid#DOUBLE} this is
     * {@link #buffer(Geometry, double, BufferParameters, EarthModel)}. On a fixed grid of longitudes and latitudes,
     * the buffer on the double grid is rounded as by {@link #reducePrecision(Geometry, Grid)}: the result is valid,
     * every vertex is a node of the grid, and its boundary lies within about 0.78 g degrees of arc of that of the
     * buffer on the double grid, for the cell size g. As for the projected buffer on a fixed grid, it is no longer
     * certain to lie within the distance of the geometry, and parts thinner than about a cell collapse.
     *
     * @param geometry the Geometry
     * @param distance the distance in metres: 0, or between 1 &micro;m and 5 000 km in absolute value
     * @param parameters the style
     * @param model the model of the earth
     * @param grid the grid: {@link Grid#DOUBLE}, or a fixed grid in degrees such as {@code Grid.fixed("0.000001")}
     * @return a Polygon or MultiPolygon, possibly empty, without Z or M
     * @throws IllegalArgumentException as {@link #buffer(Geometry, double, BufferParameters, EarthModel)}; if the
     *                                  cell size of the grid is not allowed; or as
     *                                  {@link #reducePrecision(Geometry, Grid)}
     */
    <P extends G2D> Geometry<P> buffer(final Geometry<P> geometry, final double distance,
                                       final BufferParameters parameters, final EarthModel model, final Grid grid);
}
