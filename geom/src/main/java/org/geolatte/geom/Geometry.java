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

import org.geolatte.geom.codec.Wkb;
import org.geolatte.geom.codec.WkbEncoder;
import org.geolatte.geom.codec.Wkt;
import org.geolatte.geom.crs.CoordinateReferenceSystem;
import org.geolatte.geom.crs.CoordinateReferenceSystems;
import org.geolatte.geom.crs.CrsRegistry;

import java.io.*;
import java.lang.reflect.Array;
import java.util.Arrays;

import static java.lang.String.format;

/**
 * The base class for <code>Geometry</code>s.
 *
 * @author Karel Maesen, Geovise BVBA, 2011
 */

public abstract class Geometry<P extends Position> implements Serializable {

    @Serial
    private static final long serialVersionUID = 6884205871950410216L;

    private final PositionSequence<P> positions;
    private final CoordinateReferenceSystem<P> crs;


    /**
     * Creates an empty Geometry
     *
     * @param crs the CoordinateReferenceSystem to use
     */
    protected Geometry(CoordinateReferenceSystem<P> crs) {
        this(emptyPositions(crs), crs);
    }

    static <P extends Position> PositionSequence<P> emptyPositions(CoordinateReferenceSystem<P> crs) {
        if (crs == null) throw new IllegalArgumentException("Received null CRS argument");
        return PositionSequenceBuilders.fixedSized(0, crs).toPositionSequence();
    }

    protected Geometry(PositionSequence<P> positions, CoordinateReferenceSystem<P> crs) {
        if (crs == null) throw new IllegalArgumentException("Received null CRS argument");
        if (positions == null) throw new IllegalArgumentException("Null Positions argument not allowed.");
        this.crs = crs;
        if (!positions.isEmpty()) {
            if (positions.getPositionClass() != crs.getPositionClass()) {
                throw new IllegalArgumentException("Sequence position class differs from CRS position class");
            }
            CoordinateDomain.of(crs).requireSameUnits(CoordinateDomain.of(positions.getPositionFactory()));
        }
        this.positions = positions instanceof AbstractPositionSequence<?> ? positions
                : PackedPositionSequence.copyOf(positions, Positions.getFactoryFor(crs));
    }

    @SuppressWarnings("unchecked")
    protected static <T extends Position> PositionSequence<T> nestPositionSequences(Geometry<T>[] geometries) {
        if (geometries == null || geometries.length == 0) {
            return new NestedPositionSequence<>((PositionSequence<T>[])new PositionSequence[0]);
        }
        PositionSequence<T>[] sequences = (PositionSequence<T>[]) (new PositionSequence[geometries.length]);
        int i = 0;
        for (Geometry<T> g : geometries) {
            sequences[i++] = g.getPositions();
        }
        return new NestedPositionSequence<>(sequences);
    }

    protected static <T extends Position> CoordinateReferenceSystem<T> getCrs(Geometry<T>[] geometries) {
        if (geometries == null || geometries.length == 0) {
            throw new IllegalArgumentException("An explicit CRS is required when there are no geometry members");
        }
        return geometries[0].getCoordinateReferenceSystem();
    }

    /**
     * Returns the coordinate dimension of this <code>Geometry</code>
     *
     * <p>The coordinate dimension is the number of components in the coordinates of the points in
     * this <code>Geometry</code>. </p>
     *
     * @return the coordinate dimension
     */
    public int getCoordinateDimension() {
        return getPositions().getCoordinateDimension();
    }

    /**
     * Returns the coordinate reference system of this <code>Geometry</code>
     *
     * @return the coordinate reference system of this <code>Geometry</code>
     */
    public CoordinateReferenceSystem<P> getCoordinateReferenceSystem() {
        return this.crs;
    }

    /**
     * Returns the numeric identifier of the coordinate reference system of this <code>Geometry</code>.
     *
     * <p>A SRID is usually interpreted as meaning the EPSG-code for the coordinate reference system. In this
     * implementation, this is not enforced.</p>
     *
     * @return the numeric identifier of the coordinate reference system of this <code>Geometry</code>.
     */
    public int getSRID() {
        return getCoordinateReferenceSystem().getCrsId().getCode();
    }

    /**
     * Tests whether this <code>Geometry</code> corresponds to the empty set.
     *
     * @return true if this <code>Geometry</code> corresponds to the empty set, false otherwise.
     */
    public boolean isEmpty() {
        return this.getPositions().isEmpty();
    }

    /**
     * Returns the number of positions in the <code>PositionSequence</code> of this <code>Geometry</code>.
     *
     * @return the number of positions in the <code>PositionSequence</code> of this <code>Geometry</code>.
     */
    public int getNumPositions() {
        return getPositions().size();
    }

    public Class<P> getPositionClass() {
        return !getPositions().isEmpty() ?
                getPositions().getPositionClass() :
                this.crs.getPositionClass();
    }

    /**
     * Returns the position at the specified index in the <code>PositionSequence</code> of this <code>Geometry</code>.
     *
     * @param index the position in the <code>PositionSequence</code> (first point is at index 0).
     * @return the position at the specified index in the <code>PositionSequence</code> of this <code>Geometry</code>.
     */
    public P getPositionN(int index) {
        if (index < 0 || index >= getPositions().size()) {
            throw new IndexOutOfBoundsException(String.format(
                    "Index %d out of bounds for a geometry with %d positions", index, getPositions().size()));
        }
        return getPositions().getPositionN(index);
    }

    /**
     * Checks whether a cast should succeed
     * @param castToType the target type for the cast
     * @param <Q> the Position type
     */
    protected <Q extends Position> void checkCast(Class<Q> castToType) {
        if (! castToType.isAssignableFrom(getPositionClass()) ) {
            throw new ClassCastException(format("Can't cast a %s to a %s", getPositionClass().getName(),
                    castToType.getName()));
        }
    }

    /**
     * Returns this geometry with its positions viewed as the requested type. For example, a
     * {@code Point<C3D>} can be viewed as a {@code Point<C2D>} because {@link C3D} extends {@link C2D}.
     * The positions still have all three ordinates.
     *
     * @param <Q> the position type of the returned reference
     * @param castToType the geometry's position class or one of its supertypes
     * @return this geometry
     * @throws ClassCastException if {@link #getPositionClass()} is not assignable to the requested type
     */
    @SuppressWarnings("unchecked")
    public <Q extends Position> Geometry<Q> as(Class<Q> castToType) {
        checkCast(castToType);
        return (Geometry<Q>) this;
    }

    /**
     * Returns the <code>PositionSequence</code> of this instance
     *
     * @return the <code>PositionSequence</code> of this instance
     */
    public PositionSequence<P> getPositions() {
        return this.positions;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Geometry<?> other && GeometryEquality.exact().equals(this, other);
    }

    /**
     * Returns the smallest closed XY envelope containing the positions of this geometry.
     * Z and M are ignored, including missing values. An empty geometry yields an empty envelope in its CRS.
     * @see #getBoundingBox()
     * @return the {@code Envelope} of this instance.
     */
    public Envelope<P> getEnvelope() {
        if (isEmpty()) return new Envelope<>(getCoordinateReferenceSystem());
        var bounds = bounds(2);
        return new Envelope<>(bounds.lower[0], bounds.lower[1], bounds.upper[0], bounds.upper[1], getCoordinateReferenceSystem());
    }

    /**
     * Returns the smallest closed box enclosing all positions on every CRS axis, including Z and M.
     * An empty geometry yields an empty box in its CRS.
     * @see #getEnvelope()
     * @throws IllegalArgumentException if any position has a non-finite ordinate on any axis
     */
    public Box<P> getBoundingBox(){
        if (isEmpty()) return Box.mkEmpty(crs);
        var bounds = bounds(crs.getCoordinateDimension());
        return new Box<>(Positions.mkPosition(crs, bounds.lower), Positions.mkPosition(crs, bounds.upper), crs);
    }

    /**
     * Does this {@code Geometry} has Measure (M) coordinates
     * @return true if this {@code Geometry} has Measure coordinate values
     */
    public boolean hasM(){
        return getCoordinateReferenceSystem().hasM();
    }

    /**
     * Does this {@code Geometry} has vertical or Z coordinates
     * @return true if this {@code Geometry} has vertical coordinate values
     */
    public boolean hasZ(){
        return getCoordinateReferenceSystem().hasZ();
    }

    @Override
    public int hashCode() {
        int hash = getGeometryType().hashCode();
        return isEmpty() ? hash : 31 * hash + getPositions().hashCode();
    }

    /**
     * Returns the type of this <code>Geometry</code>.
     *
     * @return the <code>GeometryType</code> of this instance.
     */
    public abstract GeometryType getGeometryType();


    /**
     * Returns the Well-Known Text (WKT) representation of this <code>Geometry</code>.
     *
     * @return the Well-Known Text (WKT) representation of this <code>Geometry</code>.
     */
    public String toString() {
        return Wkt.toWkt(this);
    }

    /**
     * Returns the topological dimension of this instance. In non-homogenous collections, this will return the largest
     * topological dimension of the contained <code>Geometries</code>.
     *
     * <p>As specified in ISO/IEC 13249-3 (SQL/MM Spatial), the dimension of the empty set is -1.</p>
     *
     * @return the topological dimension of this instance, or -1 if this instance is empty
     */
    public abstract int getDimension();

    /**
     * Copies the stored ordinates into the target CRS, filling new axes with NaN.
     * See {@link #toCrs(CoordinateReferenceSystem, double)} for unit requirements.
     *
     * @param crs target CRS
     * @param <Q> target position type
     * @return the geometry in the target CRS, or this instance for an equal or null CRS
     */
    public <Q extends Position> Geometry<Q> toCrs(CoordinateReferenceSystem<Q> crs) {
        return toCrs(crs, Double.NaN);
    }

    /**
     * Copies this geometry's ordinates into the target CRS without transforming them.
     * Missing axes receive the supplied value throughout the geometry, including polygon
     * rings and collection members. Axes absent from the target are dropped.
     *
     * @param crs target CRS
     * @param defaultCoordinateValue value for each newly added axis
     * @param <Q> target position type
     * @return the geometry in the target CRS, or this instance for an equal or null CRS
     * @throws IllegalArgumentException if retained axes have incompatible units or the
     *         copied coordinates are outside the target domain
     */
    @SuppressWarnings("unchecked")
    public <Q extends Position> Geometry<Q> toCrs(CoordinateReferenceSystem<Q> crs, double defaultCoordinateValue) {
        if (crs == null || crs.equals(getCoordinateReferenceSystem())) return (Geometry<Q>) this;
        if (!(this instanceof Complex<?, ?> complex)) {
            var copied = Positions.copy(getPositions(), Positions.getFactoryFor(crs), defaultCoordinateValue);
            return Geometries.mkGeometry(getClass(), copied, crs);
        }
        if (complex.getNumGeometries() == 0) return Geometries.mkGeometry(getClass(), crs);
        Geometry<Q>[] parts = (Geometry<Q>[]) Array.newInstance(complex.getComponentType(), complex.getNumGeometries());
        int index = 0;
        for (Geometry<?> part : complex) {
            parts[index++] = part.toCrs(crs, defaultCoordinateValue);
        }
        return Geometries.mkGeometry(getClass(), parts);
    }

    /**
     * Visits this geometry synchronously according to the callback order specified by
     * {@link GeometryVisitor}. Exceptions thrown by the visitor propagate to the caller.
     *
     * @param visitor the visitor receiving the callbacks
     * @throws NullPointerException if the visitor is null
     */
    public abstract void accept(GeometryVisitor<P> visitor);

    @Serial
    private void readObject(ObjectInputStream in) throws IOException {
        throw new InvalidObjectException("Require WKB serialization");
    }

    @Serial
    protected Object writeReplace() throws ObjectStreamException {
        WkbEncoder encoder = Wkb.newEncoder(Wkb.Dialect.POSTGIS_EWKB_2);
        ByteBuffer buffer = encoder.encode(this);
        var base = CrsRegistry.getCoordinateReferenceSystemForEPSG(Math.max(0, getSRID()),
                CoordinateReferenceSystems.PROJECTED_2D_METER);
        if (crs.equals(CoordinateReferenceSystems.adjustTo(base, hasZ(), hasM()))) {
            return new SerializationProxy(buffer);
        }
        return new CrsSerializationProxy(buffer.toByteArray(), crs);
    }

    // Keep the original proxy and its field layout for SRID-resolvable geometries.
    private record SerializationProxy(byte[] buffer) implements Serializable {
        SerializationProxy(ByteBuffer buffer) {
            this(buffer.toByteArray());
        }

        @Serial
        private Object readResolve() {
            return Wkb.fromWkb(ByteBuffer.from(buffer));
        }
    }

    private record CrsSerializationProxy(byte[] buffer, CoordinateReferenceSystem<?> crs) implements Serializable {
        @Serial
        private Object readResolve() {
            return Wkb.newDecoder(Wkb.Dialect.POSTGIS_EWKB_2).decode(ByteBuffer.from(buffer), crs);
        }
    }

    private record Bounds(double[] lower, double[] upper) {}

    private Bounds bounds(int dimension) {
        double[] lower = new double[dimension];
        double[] upper = new double[dimension];
        Arrays.fill(lower, Double.POSITIVE_INFINITY);
        Arrays.fill(upper, Double.NEGATIVE_INFINITY);
        getPositions().forEachCoordinates(coordinates -> {
            for (int i = 0; i < dimension; i++) {
                lower[i] = Math.min(lower[i], coordinates[i]);
                upper[i] = Math.max(upper[i], coordinates[i]);
            }
        });
        return new Bounds(lower, upper);
    }
}
