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
 * Copyright (C) 2010 - 2011 and Ownership of code is shared by:
 * Qmino bvba - Romeinsestraat 18 - 3001 Heverlee  (http://www.qmino.com)
 * Geovise bvba - Generaal Eisenhowerlei 9 - 2140 Antwerpen (http://www.geovise.com)
 */

package org.geolatte.geom;

import org.geolatte.geom.crs.CoordinateReferenceSystem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

/**
 * A planar surface defined by 1 exterior boundary and 0 or more interior boundaries. Each interior boundary defines a
 * hole in the <code>Polygon</code>.
 *
 * <p>The exterior boundary <code>LinearRing</code> defines the "top" of the surface which is the side of the surface
 * from which the exterior boundary appears to traverse the boundary in a counterclockwise direction. The interior
 * <code>LinearRing</code>s will have the opposite orientation and appear as clockwise when viewed from the "top".</p>
 *
 * <p>The rules that define valid <code>Polygon</code>s are as follows</p>
 * <ol>
 * <li><code>Polygon</code>s are topologically closed;</li>
 * <li>The boundary of a <code>Polygon</code> consists of a set of <code>LinearRing</code>s that make up its
 * exterior and interior boundaries;</li>
 * <li>No two rings in the boundary cross and the rings in the boundary of a <code>Polygon</code> may
 * intersect at a <code>Point</code> but only as a tangent</li>
 * <li>A <code>Polygon</code> may not have cut lines, spikes or punctures;</li>
 * <li>The interior of every <code>Polygon</code> is a connected point set; </li>
 * <li>The exterior of a <code>Polygon</code> with 1 or more holes is not connected. Each hole defines a
 * connected component of the exterior</li>
 * </ol>
 *
 * @author Karel Maesen, Geovise BVBA
 * creation-date: 4/14/11
 */
public class Polygon<P extends Position> extends Geometry<P> implements Polygonal<P>, Complex<P, LinearRing<P>> {


	private final List<LinearRing<P>> rings;


	public Polygon(CoordinateReferenceSystem<P> crs) {
		this( List.of(), crs );
	}

	/**
	 * Creates a polygon without holes. An empty sequence creates an empty polygon in the supplied CRS.
	 *
	 * @param positionSequence the positions of the exterior boundary, or an empty sequence
	 * @param crs the coordinate reference system of the polygon
	 * @throws IllegalArgumentException if either argument is null, or a non-empty sequence
	 *                                  has fewer than four positions or is not closed in X and Y
	 */
	public Polygon(PositionSequence<P> positionSequence, CoordinateReferenceSystem<P> crs) {
		this( ringsFromPositions( positionSequence, crs ), crs );
	}

	private static <P extends Position> List<LinearRing<P>> ringsFromPositions(PositionSequence<P> positions,
			CoordinateReferenceSystem<P> crs) {
		if ( positions == null ) throw new IllegalArgumentException( "Null positions argument." );
		if ( positions.isEmpty() ) return List.of();
		return List.of( new LinearRing<>( positions, crs ) );
	}

	/**
	 * Creates a polygon with the specified exterior ring and optional interior rings.
	 * Use {@link #Polygon(CoordinateReferenceSystem)} to create an empty polygon.
	 *
	 * @param exteriorRing  the exterior boundary
	 * @param interiorRings the boundaries of the holes, in order
	 * @throws IllegalArgumentException if a ring is null or empty, or the rings have different CRSs
	 */
	@SafeVarargs
	public Polygon(LinearRing<P> exteriorRing, LinearRing<P>... interiorRings) {
		this( collectRings( exteriorRing, interiorRings == null ? null : Arrays.asList( interiorRings ) ),
				exteriorRing.getCoordinateReferenceSystem() );
	}

	/**
	 * Creates a polygon from its rings. The first ring is the exterior boundary, and the others
	 * are the boundaries of the holes, in order.
	 * Use {@link #Polygon(CoordinateReferenceSystem)} to create an empty polygon.
	 *
	 * @param rings the exterior ring followed by the interior rings
	 * @throws IllegalArgumentException if the list is null or empty, a ring is null or empty,
	 *                                  or the rings have different CRSs
	 */
	public Polygon(List<LinearRing<P>> rings) {
		this( collectRings( first( rings ), rings.subList( 1, rings.size() ) ),
				rings.get( 0 ).getCoordinateReferenceSystem() );
	}

	private Polygon(List<LinearRing<P>> rings, CoordinateReferenceSystem<P> crs) {
		super( rings.isEmpty() ? emptyPositions( crs ) : nestPositionSequences( rings ), crs );
		this.rings = rings;
	}

	private static <P extends Position> LinearRing<P> first(List<LinearRing<P>> rings) {
		if ( rings == null || rings.isEmpty() ) {
			throw new IllegalArgumentException( "An explicit CRS is required when there are no rings" );
		}
		return rings.get( 0 );
	}

	private static <P extends Position> List<LinearRing<P>> collectRings(
			LinearRing<P> exteriorRing,
			List<LinearRing<P>> interiorRings) {
		if ( exteriorRing == null || exteriorRing.isEmpty() ) {
			throw new IllegalArgumentException( "A polygon requires a non-empty exterior ring." );
		}
        if ( interiorRings == null ) {
            throw new IllegalArgumentException( "Null interior ring array." );
        }
		List<LinearRing<P>> rings = new ArrayList<>( 1 + interiorRings.size() );
		rings.add( exteriorRing );
		for ( LinearRing<P> ring : interiorRings ) {
            if ( ring == null || ring.isEmpty() ) {
                throw new IllegalArgumentException(
                        "Interior rings must be non-empty." );
            }
			if ( !ring.getCoordinateReferenceSystem().equals( exteriorRing.getCoordinateReferenceSystem() ) ) {
				throw new IllegalArgumentException( "Linear ring with different CRS than exterior boundary." );
			}
			rings.add( ring );
		}
		return List.copyOf( rings );
	}

	/**
	 * Returns the exterior boundary of this <code>Polygon</code>.
	 *
	 * @return a <code>LinearRing</code> representing the exterior boundary of this <code>Polygon</code>.
	 */
	public LinearRing<P> getExteriorRing() {
		return this.isEmpty() ?
				new LinearRing<>( getPositions(), getCoordinateReferenceSystem() ) :
				this.rings.get( 0 );
	}

	/**
	 * returns the number of interior boundaries.
	 *
	 * @return the number of interior boundaries
	 */
	public int getNumInteriorRing() {
		return this.isEmpty() ?
				0 :
				this.rings.size() - 1;
	}

	/**
	 * Returns the specified interior ring.
	 *
	 * @param index the (zero-based) position of the interior boundary in the list of interior boundaries.
	 * @return the <code>LinearRing</code> at the position specified by the parameter index.
	 */
	public LinearRing<P> getInteriorRingN(int index) {
		if ( index < 0 || index >= getNumInteriorRing() ) {
			throw new IndexOutOfBoundsException( String.format(
					"Index %d out of bounds for a polygon with %d interior rings", index, getNumInteriorRing() ) );
		}
		return this.rings.get( index + 1 );
	}


	@Override
	public int getDimension() {
		return isEmpty() ? -1 : 2;
	}

	@Override
	public GeometryType getGeometryType() {
		return GeometryType.POLYGON;
	}

	/**
	 * Returns an <code>Iterator</code> over the boundaries of this <code>Polygon</code>.
	 *
	 * <p>The boundaries are returned in order, with the first element being the exterior boundary.</p>
	 *
	 * @return an <code>Iterator</code> over the boundaries of this <code>Polygon</code>.
	 */
	public Iterator<LinearRing<P>> iterator() {
		return rings.iterator();
	}

	@Override
	public void accept(GeometryVisitor<P> visitor) {
		visitor.visit(this);
	}

	@Override
	public int getNumGeometries() {
		return rings.size();
	}

	@Override
	@SuppressWarnings("rawtypes")
	public Class<? extends Geometry> getComponentType() {
		return LinearRing.class;
	}

	/**
	 * Returns the components
	 *
	 * @return an array containing all component objects
	 */
	@Override
	public List<LinearRing<P>> components() {
		return this.rings;
	}

	@Override
	public <Q extends Position> Polygon<Q> as(Class<Q> castToType) {
		return (Polygon<Q>) super.as(castToType);
	}
}
