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

import org.geolatte.geom.GeographicGeometryOperations.EarthModel;
import org.geolatte.geom.geodesic.Geodesic;
import org.geolatte.geom.geodesic.GeodesicData;
import org.geolatte.geom.geodesic.GeodesicMask;

import java.util.ArrayList;
import java.util.List;

/**
 * The constructions of the geographic buffer: points at a distance and azimuth from a position, the azimuths of great
 * elliptic arcs at their ends, and the subdivision of an arc so that the chords between its offset points stay within
 * the buffer.
 *
 * <p>Distances are geodesic distances on the ellipsoid ({@link EarthModel#SPHEROID}), or on the sphere of radius
 * R&#8321; with the geodetic latitude as spherical latitude ({@link EarthModel#SPHERE}). Both are computed with
 * GeographicLib's {@code Direct}, which is exact for a sphere (f = 0).</p>
 *
 * <p><b>Margins</b> (see {@code docs/geographic-buffer.md}, &sect;2). The pieces of the buffer are built at the
 * distance d&prime; = d &minus; &epsilon;. A chord C (great elliptic arc) whose ends lie at distance at most h from
 * the ends of an arc E stays within h + &Lambda;(D)/8 of the corresponding points of E, with</p>
 * <pre>
 *   &Lambda;(D) = 2 |E| |C| &radic;K tan(&radic;K D / 2) + k(|E|&sup2; + |C|&sup2;)
 * </pre>
 * <p>where |E| and |C| are the lengths of the arc and the chord, K the largest Gaussian curvature, k the largest
 * geodesic curvature of a great ellipse, and D &le; &pi;/(2&radic;K) any bound of the distance between corresponding
 * points. The triangle inequality gives D&#8320; = h + (|C| + |E|)/2; the lemma then gives the sharper
 * D&#8321; = h + &Lambda;(D&#8320;)/8. A second lemma, on linear correspondence, bounds the distance between the
 * points N(&alpha;p + &beta;q) of the chord and N(&alpha;a + &beta;b) of the arc (N the central projection onto the
 * ellipsoid) by h (a&sup2; + b&sup2;)/(2ab) / (cos &phi; cos(&omega; + &phi;&#8320; + &phi;&#8321;)), without a
 * curvature term (see {@link #linearChordFits}). The arcs are subdivided until one of the two bounds is within
 * h + 10<sup>&minus;3</sup> d, the allowance. The margin &epsilon; also covers the spokes from a vertex to its offset points (great elliptic arcs
 * of length at most (a/b)&sup3; times the distance, so within k(a/b)<sup>6</sup> d&sup2;/8 of the vertex), the
 * accuracy of {@code Direct} (15 nm), the rounding of the constructed positions and the snap rounding (7 nm).</p>
 *
 * <p>The distance must be at most {@link #maxDistance}: then every bound that the proof needs holds, on any oblate
 * ellipsoid or sphere.</p>
 */
final class GeographicOffsets {

    /** The largest buffer distance in metres. */
    static final double MAX_DISTANCE = 5e6;
    /**
     * The smallest buffer distance in metres, other than 0. The pieces are built at a distance that is reduced by
     * an absolute margin of 10<sup>&minus;7</sup> m; below that margin the reduced distance would be negative.
     */
    static final double MIN_DISTANCE = 1e-6;
    /** The largest distance of a mitre or square corner from its vertex, in metres. */
    static final double MAX_EXTENT = 9e6;
    /** The relative allowance for the bulge of the chords. */
    static final double BULGE = 1e-3;
    /** The absolute margin for the geodesic computations, rounding and snap rounding, in metres. */
    private static final double MARGIN = 1e-7;
    /**
     * A bound in metres of the distance from a constructed offset point to its base position beyond the requested
     * distance: the accuracy of {@code Direct} (15 nm), plus the vectors of both positions, which lie within
     * 4.92&middot;10<sup>&minus;16</sup> rad of their longitudes and latitudes.
     */
    static final double DIRECT = 3e-8;
    /** The largest buffer distance relative to b&sup2;/a, the smallest radius of curvature (or to the sphere radius). */
    private static final double MAX_RELATIVE = 0.8;
    /** The deepest subdivision of an arc, and the most segments of a circle arc; never reached. */
    private static final int MAX_DEPTH = 40, MAX_SEGMENTS = 1 << 12;
    /** A relative margin for the rounding of bounds. */
    private static final double ROUNDING = 1 + 1e-12;

    private final Geodesic geodesic;
    private final boolean sphere;
    /** the squared semi-axes of the surface (1 for the sphere) */
    private final double a2, b2;
    /** the semi-axes of the surface (1 for the sphere), which map the normals to the unit sphere of positions */
    private final double sa, sb;
    /**
     * (a&sup2; + b&sup2;)/(2ab): the largest norm of the projection onto a tangent plane along the direction of its
     * position (1 for the sphere)
     */
    private final double oblique;
    /** the square root of the largest Gaussian curvature, the largest geodesic curvature of a great ellipse */
    private final double sqrtK, k;
    /** an upper bound of the length per radian of normal angle */
    private final double rho;
    /** the largest distance for which the lemma on chords holds: &pi;/(2&radic;K) */
    private final double reach;
    /** the distance, its reduced value at which the pieces are built, and the allowance for chords */
    final double d, reduced, allowance;

    GeographicOffsets(Frame frame, EarthModel model, double distance) {
        this.d = distance;
        this.sphere = model == EarthModel.SPHERE;
        // the largest normal curvature
        double kappa;
        if (sphere) {
            double r = frame.sphereRadius;
            this.geodesic = new Geodesic(r, 0);
            this.a2 = this.b2 = 1;
            this.sa = this.sb = 1;
            this.oblique = 1;
            this.sqrtK = 1 / r;
            this.k = 0;
            this.rho = r;
            kappa = 1 / r;
        } else {
            double a = frame.a, b = frame.a * (1 - frame.f), e2 = frame.f * (2 - frame.f);
            this.geodesic = frame.geodesic;
            this.a2 = a * a;
            this.b2 = b * b;
            this.sa = a;
            this.sb = b;
            this.oblique = (a / b + b / a) / 2 * ROUNDING;
            this.sqrtK = 1 / b;
            this.k = e2 / (2 * Math.sqrt(1 - e2)) / (a * (1 - e2));
            this.rho = a * a / b;
            kappa = a / (b * b);
        }
        this.reach = Math.PI / 2 / sqrtK / ROUNDING;
        this.allowance = BULGE * distance;
        // the spokes: great elliptic arcs of length at most rho * kappa times the distance
        double spoke = rho * kappa * distance;
        double epsilon = Math.max(allowance, k * spoke * spoke / 8) * ROUNDING + MARGIN + 1e-15 * distance;
        this.reduced = distance - epsilon;
    }

    /**
     * The largest buffer distance in metres: {@link #MAX_DISTANCE}, and at most 0.8 b&sup2;/a on the ellipsoid, or
     * 0.8 times the radius of the sphere.
     *
     * @throws IllegalArgumentException if the ellipsoid is prolate
     */
    static double maxDistance(Frame frame, EarthModel model) {
        if (model == EarthModel.SPHERE) return Math.min(MAX_DISTANCE, MAX_RELATIVE * frame.sphereRadius);
        if (frame.f < 0) throw new IllegalArgumentException("The buffer does not support prolate ellipsoids");
        double b = frame.a * (1 - frame.f);
        return Math.min(MAX_DISTANCE, MAX_RELATIVE * b * b / frame.a);
    }

    /**
     * An upper bound of the length of a great elliptic arc per radian of the angle between the normals of its ends.
     */
    double rho() {
        return rho;
    }

    /**
     * The position at the distance and azimuth from p, rounded to longitude and latitude in degrees.
     */
    NVector direct(NVector p, double azimuth, double distance) {
        GeodesicData g = geodesic.Direct(p.getLat(), p.getLon(), azimuth, distance);
        return NVector.of(g.lon2, Math.max(-90, Math.min(90, g.lat2)));
    }

    /**
     * The position at the distance and azimuth from p, and the azimuth of the geodesic there: {lon, lat, azimuth}.
     */
    double[] directWithAzimuth(NVector p, double azimuth, double distance) {
        GeodesicData g = geodesic.Direct(p.getLat(), p.getLon(), azimuth, distance);
        return new double[]{g.lon2, Math.max(-90, Math.min(90, g.lat2)), g.azi2};
    }

    /**
     * The azimuth in degrees of the great elliptic arc from a to b, at a ({@code atEnd} false) or at b, in the
     * direction from a to b.
     */
    double azimuth(NVector a, NVector b, boolean atEnd) {
        double[] u = BoxTree.unit(a), v = BoxTree.unit(b);
        // the normal of the great circle of normals, from the difference vector for accuracy on short arcs
        double dx = v[0] - u[0], dy = v[1] - u[1], dz = v[2] - u[2];
        double mx = u[1] * dz - u[2] * dy, my = u[2] * dx - u[0] * dz, mz = u[0] * dy - u[1] * dx;
        // the normal of the plane of the section: m = (a^2 n_x, a^2 n_y, b^2 n_z)
        double nx = mx / a2, ny = my / a2, nz = mz / b2;
        NVector p = atEnd ? b : a;
        double[] w = atEnd ? v : u;
        // the tangent n x N, which points from a to b
        double tx = ny * w[2] - nz * w[1], ty = nz * w[0] - nx * w[2], tz = nx * w[1] - ny * w[0];
        return azimuth(p, tx, ty, tz);
    }

    /**
     * The azimuth in degrees of the direction t (a vector in space) at position p: from the north, clockwise. At a
     * pole, the north is that of the meridian of the longitude of p, as in GeographicLib.
     */
    static double azimuth(NVector p, double tx, double ty, double tz) {
        double lon = Math.toRadians(p.getLon()), lat = Math.toRadians(p.getLat());
        double sinLon = Math.sin(lon), cosLon = Math.cos(lon), sinLat = Math.sin(lat), cosLat = Math.cos(lat);
        double east = -sinLon * tx + cosLon * ty;
        double north = -sinLat * cosLon * tx - sinLat * sinLon * ty + cosLat * tz;
        return Math.toDegrees(Math.atan2(east, north));
    }

    /**
     * The angle between the normals of two positions, in radians.
     */
    static double angle(NVector a, NVector b) {
        double[] u = BoxTree.unit(a), v = BoxTree.unit(b);
        double dx = v[0] - u[0], dy = v[1] - u[1], dz = v[2] - u[2];
        double cx = u[1] * dz - u[2] * dy, cy = u[2] * dx - u[0] * dz, cz = u[0] * dy - u[1] * dx;
        return Math.atan2(Math.sqrt(cx * cx + cy * cy + cz * cz), u[0] * v[0] + u[1] * v[1] + u[2] * v[2]);
    }

    /**
     * An upper bound of the length of the great elliptic arc between two positions.
     */
    double length(NVector a, NVector b) {
        return rho * angle(a, b) * (1 + 1e-14) + 1e-9;
    }

    /**
     * Whether the chord from p to q, whose ends lie at most the given distance (plus {@link #DIRECT}) from the ends m0
     * and m1 of an arc, stays within the allowance of the corresponding points of that arc: by the lemma on linear
     * correspondence, or else by the lemma on corresponding points.
     */
    boolean chordFits(NVector m0, NVector m1, NVector p, NVector q, double distance) {
        return linearChordFits(m0, m1, p, q, distance) || chordFits(length(m0, m1), p, q, distance);
    }

    /**
     * The lemma on linear correspondence ({@code docs/geographic-buffer.md} &sect;2.2): the points N(&alpha;p +
     * &beta;q) of the chord and N(&alpha;m0 + &beta;m1) of the arc, with N the central projection onto the ellipsoid,
     * are at most h (a&sup2; + b&sup2;)/(2ab) / (cos &phi; cos(&omega; + &phi;&#8320; + &phi;&#8321;)) apart. Here
     * h bounds the distances between the ends, 2&omega;, 2&phi;&#8320; and 2&phi;&#8321; are the angles between the
     * images on the unit sphere of m0 and m1, m0 and p, and m1 and q, and &phi; = max(&phi;&#8320;, &phi;&#8321;).
     * The bound does not depend on the curvature of the great ellipses, so it holds long chords at small distances.
     */
    boolean linearChordFits(NVector m0, NVector m1, NVector p, NVector q, double distance) {
        double[] u0 = sphereImage(m0), u1 = sphereImage(m1), up = sphereImage(p), uq = sphereImage(q);
        double omega = halfAngle(u0, u1), phi0 = halfAngle(u0, up), phi1 = halfAngle(u1, uq);
        double sum = omega + phi0 + phi1;
        if (!(sum <= 1)) return false;
        double h = distance + DIRECT;
        double bound = h * oblique / (Math.cos(Math.max(phi0, phi1)) * Math.cos(sum)) * ROUNDING;
        return bound <= h + allowance;
    }

    // the image on the unit sphere, by (x/a, y/a, z/b), of the position with the given normal
    private double[] sphereImage(NVector v) {
        double[] n = BoxTree.unit(v);
        double x = sa * n[0], y = sa * n[1], z = sb * n[2];
        double r = Math.sqrt(x * x + y * y + z * z);
        return new double[]{x / r, y / r, z / r};
    }

    // an upper bound of half the angle between two unit vectors (computed ones, within 10^-15 of unit length)
    private static double halfAngle(double[] u, double[] v) {
        double dx = u[0] - v[0], dy = u[1] - v[1], dz = u[2] - v[2];
        double chord = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return Math.asin(Math.min(1, chord / 2 * ROUNDING + 1e-15)) * ROUNDING + 1e-15;
    }

    /**
     * Whether the chord from p to q, whose ends lie at most the given distance (plus {@link #DIRECT}) from the ends of
     * an arc of length at most e, stays within the allowance of the corresponding points of that arc, by the lemma on
     * corresponding points.
     */
    boolean chordFits(double e, NVector p, NVector q, double distance) {
        double c = length(p, q);
        double h = distance + DIRECT;
        // corresponding points are at most d0 apart by the triangle inequality, and at most d1 by the lemma with d0
        double d0 = (h + (c + e) / 2) * ROUNDING;
        if (!(d0 <= reach)) return false;
        double d1 = Math.min(d0, (h + bulge(e, c, d0) / 8) * ROUNDING);
        return bulge(e, c, d1) / 8 <= allowance;
    }

    // the bound Λ of the second derivative of the distance between corresponding points that are at most D apart
    private double bulge(double e, double c, double D) {
        return 2 * e * c * sqrtK * Math.tan(sqrtK * D / 2) + k * (e * e + c * c);
    }

    /**
     * Whether a chord of length at most c between two points at the given distance (plus {@link #DIRECT}) from a
     * position stays within the allowance: with the arc E reduced to that position, &Lambda; = k c&sup2;.
     */
    boolean circleChordFits(double c, double distance) {
        double d0 = (distance + DIRECT + c / 2) * ROUNDING;
        return d0 <= reach && k * c * c / 8 <= allowance;
    }

    /**
     * The offset of the arc from a to b at the given distance to its right: the positions at that distance from a and
     * b, perpendicular to the arc, and between them from points of the arc as needed, so that each chord stays within
     * the allowance. The first and last positions are the offsets of a and b.
     */
    NVector[] offset(NVector a, NVector b, double distance) {
        NVector start = direct(a, azimuth(a, b, false) + 90, distance);
        NVector end = direct(b, azimuth(a, b, true) + 90, distance);
        if (chordFits(a, b, start, end, distance)) return new NVector[]{start, end};
        List<NVector> result = new ArrayList<>();
        result.add(start);
        subdivide(a, b, 0, 1, start, end, distance, result, 0);
        result.add(end);
        return result.toArray(new NVector[0]);
    }

    // adds the interior offset points of the part [t0, t1] of the arc from a to b (by the fraction of the angle)
    private void subdivide(NVector a, NVector b, double t0, double t1, NVector p0, NVector p1, double distance,
                           List<NVector> out, int depth) {
        NVector m0 = t0 == 0 ? a : at(a, b, t0), m1 = t1 == 1 ? b : at(a, b, t1);
        if (chordFits(m0, m1, p0, p1, distance)) return;
        if (depth == MAX_DEPTH) throw new IllegalStateException("An arc of the buffer does not subdivide");
        double t = 0.5 * (t0 + t1);
        NVector m = at(a, b, t);
        NVector pm = direct(m, azimuth(a, m, true) + 90, distance);
        subdivide(a, b, t0, t, p0, pm, distance, out, depth + 1);
        out.add(pm);
        subdivide(a, b, t, t1, pm, p1, distance, out, depth + 1);
    }

    /**
     * The position at the fraction t of the angle along the great elliptic arc from a to b, rounded to longitude and
     * latitude.
     */
    static NVector at(NVector a, NVector b, double t) {
        double[] u = BoxTree.unit(a), v = BoxTree.unit(b);
        double angle = angle(a, b);
        double s = Math.sin(angle);
        double wa = Math.sin((1 - t) * angle) / s, wb = Math.sin(t * angle) / s;
        double x = wa * u[0] + wb * v[0], y = wa * u[1] + wb * v[1], z = wa * u[2] + wb * v[2];
        return NVector.of(NVector.toLongitude(x, y), NVector.toLatitude(x, y, z));
    }

    /**
     * The interior positions of a circle arc of radius r around p, from the position {@code first} at azimuth
     * {@code from} counterclockwise (decreasing azimuth) over the angle {@code total} in degrees to the position
     * {@code last}: divided as in JTS into round(total / quantum) equal parts, and more if a chord would leave the
     * allowance.
     */
    List<NVector> arc(NVector p, NVector first, NVector last, double from, double total, double quantum, double r) {
        int segments = Math.max(1, (int) (total / quantum + 0.5));
        while (true) {
            List<NVector> out = new ArrayList<>(segments);
            double increment = total / segments;
            NVector previous = first;
            boolean fits = true;
            for (int s = 1; s <= segments; s++) {
                NVector q = s == segments ? last : direct(p, from - s * increment, r);
                fits &= circleChordFits(length(previous, q), r);
                if (s < segments) out.add(q);
                previous = q;
            }
            if (fits) return out;
            if (segments >= MAX_SEGMENTS) throw new IllegalStateException("A circle arc of the buffer does not fit");
            segments *= 2;
        }
    }
}
