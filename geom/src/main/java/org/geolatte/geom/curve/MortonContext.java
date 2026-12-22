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
 * Copyright (C) 2010 - 2013 and Ownership of code is shared by:
 * Qmino bvba - Romeinsestraat 18 - 3001 Heverlee  (http://www.qmino.com)
 * Geovise bvba - Generaal Eisenhowerlei 9 - 2140 Antwerpen (http://www.geovise.com)
 */

package org.geolatte.geom.curve;

import org.geolatte.geom.Envelope;
import org.geolatte.geom.C2D;
import org.geolatte.geom.crs.CoordinateReferenceSystem;

/**
 * A context for the calculation of Morton codes.
 *
 * <p>This class holds the rectangular spatial extent and maximum tree depth of the implied
 * QuadTree-index for a {@code MortonCode}.</p>
 *
 * @author Karel Maesen, Geovise BVBA
 *         creation-date: 2/19/13
 */
public class MortonContext<P extends C2D> {

    private static final int MAX_DEPTH = Integer.SIZE - 1;
    final private static String ERR_MSG_NULL = "No Null arguments allowed.";
    final private int depth;
    final private Envelope<P> extent;
    private final long numOfDivisionsAlongAxis;
    final private double leafWidth;
    final private double leafHeight;

    /**
     * Constructs a {@code MortonContext} with the specified extent and max. tree-depth
     * <p>
     * Each axis must have a finite positive span. Its nominal leaf size must be at least
     * the largest spacing between adjacent doubles inside that axis interval.
     *
     * @param extent the closed rectangular extent
     * @param depth  the number of subdivisions from root to leaf, from 0 to 31 inclusive
     * @throws IllegalArgumentException if the extent is null, either axis fails these requirements, or the depth is outside this range
     */
    public MortonContext(Envelope<P> extent, int depth) {
        if (extent == null) {
            throw new IllegalArgumentException(ERR_MSG_NULL);
        }

        if (depth < 0 || depth > MAX_DEPTH) {
            throw new IllegalArgumentException("Morton depth must be between 0 and " + MAX_DEPTH + " inclusive.");
        }
        this.depth = depth;
        this.extent = extent;

        this.numOfDivisionsAlongAxis = 1L << depth;
        this.leafWidth = checkedLeafSize(extent.lowerLeft().getX(), extent.upperRight().getX(), depth);
        this.leafHeight = checkedLeafSize(extent.lowerLeft().getY(), extent.upperRight().getY(), depth);
    }

    private static double checkedLeafSize(double min, double max, int depth) {
        double span = max - min;
        if (!(span > 0) || !Double.isFinite(span)) {
            throw new IllegalArgumentException("Morton extents require finite, positive X and Y spans.");
        }
        // Use the spacing on the inside of each endpoint, including at a power of two.
        double spacing = Math.max(Math.nextUp(min) - min, max - Math.nextDown(max));
        if (span < Math.scalb(spacing, depth)) {
            throw new IllegalArgumentException("Morton depth exceeds the coordinate resolution of the extent.");
        }
        return Math.scalb(span, -depth);
    }

    /**
     * Returns the maximum X-coordinate of the extent.
     *
     * @return the maximum X-coordinate of the extent
     */
    public double getMaxX() {
        return extent.upperRight().getCoordinate(0);
    }

    /**
     * Returns the maximum Y-coordinate of the extent.
     *
     * @return the maximum Y-coordinate of the extent
     */
    public double getMaxY() {
        return extent.upperRight().getCoordinate(1);
    }

    /**
     * Returns the minimum X-coordinate of the extent
     *
     * @return the minimum X-coordinate of the extent
     */
    public double getMinX() {
        return extent.lowerLeft().getCoordinate(0);
    }
    /**
     * Returns the minimum Y-coordinate of the extent
     *
     * @return the minimum Y-coordinate of the extent
     */
    public double getMinY() {
        return extent.lowerLeft().getCoordinate(1);
    }

    /**
     * Returns the maximum tree-depth
     *
     * @return the maximum tree-depth
     */
    public int getDepth() {
        return depth;
    }

    /**
     * Returns the coordinate reference system of the spatial extent
     *
     * @return the coordinate reference system of the spatial extent
     */
    public CoordinateReferenceSystem<?> getCoordinateReferenceSystem() {
        return extent.getCoordinateReferenceSystem();
    }

    /**
     * Returns the number of subdivisions along an (X- or Y-)axis.
     *
     * <p>The leaves of a Quadtree form a grid-cell structure that completely
     * covers the extent. This method returns the number of subdivisions along
     * a single axis. It is the square root of the total number of leaves.</p>
     *
     * @return the number of subdivisions along an (X- or Y-)axis.
     */
    long getNumberOfDivisionsAlongAxis() {
        return this.numOfDivisionsAlongAxis;
    }

    /** @return the extent width divided by the number of cells per axis */
    double getLeafWidth() {
        return this.leafWidth;
    }

    /** @return the extent height divided by the number of cells per axis */
    double getLeafHeight() {
        return this.leafHeight;
    }

    /**
     * Checks whether the position's XY coordinates lie in the closed extent.
     *
     * @param pos a position expressed in the context's CRS
     * @return true if the specified point is contained in the extent, false otherwise
     * @throws IllegalArgumentException if the position class differs from the CRS's position class
     */
    public boolean extentContains(P pos) {
        return this.extent.contains(pos);
    }

    /**
     * Checks closed-envelope containment. An empty envelope is contained in the extent,
     * although it has no Morton code.
     *
     * @param envelope an {@code Envelope} value
     * @return true if the specified envelope is contained in the extent, false otherwise
     * @throws IllegalArgumentException if a non-empty envelope has a different coordinate reference system
     */
    public boolean extentContains(Envelope<P> envelope) {
        return this.extent.contains(envelope);
    }

    /**
     * Returns the spatial extent of this instance
     * @return an {@code Envelope} representing the spatial extent of this instance
     */
    public Envelope<P> getExtent() {
        return extent;
    }
}
