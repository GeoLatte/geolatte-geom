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

import org.geolatte.geom.C2D;
import org.geolatte.geom.Envelope;
import org.geolatte.geom.Geometry;

/**
 * Labels nodes of a rectangular quadtree using Morton (Z-order) codes.
 * Each digit selects a quadrant: 0 southwest, 1 northwest, 2 southeast, 3 northeast.
 * Digits run from root to leaf, leading zeros are significant, and the empty string denotes the root.
 * At each subdivision, a point whose X equals the cell's midpoint X goes east.
 * A point whose Y equals the cell's midpoint Y goes north. The outer maximum belongs to the last cell.
 * Only X and Y participate in the encoding.
 *
 * @author Karel Maesen, Geovise BVBA
 */
public class MortonCode<P extends C2D> {

    private final MortonContext<P> mortonContext;

    /**
     * @param mortonContext the extent, coordinate reference system and maximum code length
     * @throws IllegalArgumentException if the context is null
     */
    public MortonCode(MortonContext<P> mortonContext) {
        if (mortonContext == null) throw new IllegalArgumentException("A Morton context is required.");
        this.mortonContext = mortonContext;
    }

    /**
     * Encodes a geometry's XY envelope using {@link #ofEnvelope(Envelope)}.
     * @param geometry a geometry in the context's CRS
     * @return the code of the deepest cell containing the geometry's closed XY envelope
     * @throws IllegalArgumentException if the geometry is null, empty, outside the extent or in a different CRS
     */
    public String ofGeometry(Geometry<P> geometry) {
        if (geometry == null || geometry.isEmpty()) throw new IllegalArgumentException("A non-empty geometry is required.");
        return ofEnvelope(geometry.getEnvelope());
    }

    /**
     * Descends while a child's closed bounds contain the entire envelope. An envelope may touch
     * the child's edge. If it lies entirely on a dividing line, it goes east or north on that axis.
     * @param envelope a closed XY envelope in the context's CRS
     * @return the code of the deepest containing cell, up to the context depth
     * @throws IllegalArgumentException if the envelope is null, empty, outside the extent or in a different CRS
     */
    public String ofEnvelope(Envelope<P> envelope) {
        if (envelope == null || envelope.isEmpty() || !mortonContext.extentContains(envelope)) {
            throw new IllegalArgumentException("A non-empty envelope inside the Morton extent is required.");
        }
        return containingCellCode(envelope.lowerLeft(), envelope.upperRight());
    }

    /**
     * @param pos a position expressed in the context's CRS; a bare position carries no CRS identifier
     * @return the code of the leaf owning this position, of length {@link #getMaxLength()}
     * @throws IllegalArgumentException if the position is null, empty, outside the extent or of the wrong position class
     */
    public String ofPosition(P pos) {
        if (pos == null || !mortonContext.extentContains(pos)) {
            throw new IllegalArgumentException("A position inside the Morton extent is required.");
        }
        return containingCellCode(pos, pos);
    }

    private String containingCellCode(P lower, P upper) {
        StringBuilder path = new StringBuilder(getMaxLength());
        Cell cell = new Cell(mortonContext.getExtent());
        for (int level = 0; level < getMaxLength(); level++) {
            int digit = cell.containingQuadrant(lower, upper);
            if (digit < 0) break;
            path.append((char) ('0' + digit));
            cell.descend(digit);
        }
        return path.toString();
    }

    /** @return the depth of the context, which is the maximum code length */
    public int getMaxLength() {
        return mortonContext.getDepth();
    }

    /**
     * Decodes the closed bounds of a quadtree node. Encoding the returned envelope in this context
     * recovers the supplied code. Decoding the code of an arbitrary envelope returns its enclosing cell.
     * @param mortonCode zero or more digits from 0 through 3, up to the context depth
     * @return the closed cell envelope, or the whole extent for the empty string
     * @throws IllegalArgumentException if the code is null, too long or contains another character
     */
    public Envelope<P> envelopeOf(String mortonCode) {
        if (mortonCode == null || mortonCode.length() > getMaxLength()) {
            throw new IllegalArgumentException("Expected a Morton code of at most " + getMaxLength() + " digits.");
        }
        int level = mortonCode.length();
        if (level == 0) return mortonContext.getExtent();
        Cell cell = new Cell(mortonContext.getExtent());
        for (int i = 0; i < level; i++) {
            int digit = mortonCode.charAt(i) - '0';
            if (digit < 0 || digit > 3) throw new IllegalArgumentException("Morton digits must be 0 through 3.");
            cell.descend(digit);
        }
        return new Envelope<>(cell.minX, cell.minY, cell.maxX, cell.maxY,
                mortonContext.getExtent().getCoordinateReferenceSystem());
    }

    /** Bounds and split coordinates shared by the encoder and decoder during a single traversal. */
    private static final class Cell {
        double minX, minY, maxX, maxY, splitX, splitY;

        Cell(Envelope<? extends C2D> extent) {
            minX = extent.lowerLeft().getX();
            minY = extent.lowerLeft().getY();
            maxX = extent.upperRight().getX();
            maxY = extent.upperRight().getY();
            updateSplits();
        }

        int containingQuadrant(C2D lower, C2D upper) {
            boolean east = lower.getX() >= splitX;
            boolean north = lower.getY() >= splitY;
            if ((!east && upper.getX() > splitX) || (!north && upper.getY() > splitY)) {
                return -1; // The envelope extends strictly to both sides of a dividing line.
            }
            return (east ? 2 : 0) + (north ? 1 : 0);
        }

        void descend(int digit) {
            if ((digit & 2) == 0) maxX = splitX;
            else minX = splitX;
            if ((digit & 1) == 0) maxY = splitY;
            else minY = splitY;
            updateSplits();
        }

        private void updateSplits() {
            splitX = midpoint(minX, maxX);
            splitY = midpoint(minY, maxY);
        }

        private static double midpoint(double min, double max) {
            double sum = min + max;
            return Double.isFinite(sum) ? sum * 0.5 : min * 0.5 + max * 0.5;
        }
    }
}
