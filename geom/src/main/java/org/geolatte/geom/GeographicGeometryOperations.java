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

import org.geolatte.geom.cga.geographic.GeodesicDensifier;
import org.geolatte.geom.cga.geographic.GeodesicMeasures;

import java.util.Objects;

/**
 * Defines operations on {@code Geometry}s with geographic (longitude/latitude) coordinate reference systems.
 *
 * <h2>Semantics</h2>
 *
 * <ul>
 *   <li><b>The surface</b> is the ellipsoid of the CRS's datum. A CRS without a datum uses the WGS 84 ellipsoid.
 *   Coordinates in another angular unit than the degree are converted with the unit's conversion factor. Heights
 *   and measures (Z and M) are ignored.</li>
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
 *   <li><b>Empty geometries.</b> The length of an empty geometry is 0; its perimeter, and the distance to or from
 *   it, are NaN.</li>
 *   <li><b>Invalid coordinates.</b> A latitude outside [&minus;90&deg;, 90&deg;], or a coordinate that is NaN or
 *   infinite, makes a measure throw an {@code IllegalArgumentException}. Longitudes outside [&minus;180&deg;,
 *   180&deg;] wrap around.</li>
 * </ul>
 *
 * <p>The measures and {@code densifyGeodesic} have default implementations, shared by all implementations of this
 * interface.</p>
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
}
