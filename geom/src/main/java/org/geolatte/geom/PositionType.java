package org.geolatte.geom;

import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Built-in Cartesian and geographic tuple layouts, in normalized axis order. */
public enum PositionType {
    C2D(C2D.class, false, false, C2D::new),
    C2DM(C2DM.class, false, true, C2DM::new),
    C3D(C3D.class, true, false, C3D::new),
    C3DM(C3DM.class, true, true, C3DM::new),
    G2D(G2D.class, false, false, G2D::new),
    G2DM(G2DM.class, false, true, G2DM::new),
    G3D(G3D.class, true, false, G3D::new),
    G3DM(G3DM.class, true, true, G3DM::new);

    private static final Map<Class<? extends Position>, PositionType> BY_CLASS = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(layout -> layout.factory.forClass(), Function.identity()));

    private final boolean hasZ;
    private final boolean hasM;
    private final int dimension;
    private final Reader<?> reader;
    private final Factory<?> factory;

    <P extends Position> PositionType(Class<P> type, boolean hasZ, boolean hasM, Reader<P> reader) {
        this.hasZ = hasZ;
        this.hasM = hasM;
        this.dimension = 2 + (hasZ ? 1 : 0) + (hasM ? 1 : 0);
        this.reader = reader;
        var domain = G2D.class.isAssignableFrom(type) ? CoordinateDomain.DEGREES : CoordinateDomain.CARTESIAN;
        this.factory = new Factory<>(this, type, domain);
    }

    /** Returns the built-in layout for the given position class. */
    public static PositionType forClass(Class<? extends Position> positionClass) {
        var layout = BY_CLASS.get(positionClass);
        if (layout == null) throw new UnsupportedOperationException("Unsupported position type: " + positionClass);
        return layout;
    }

    static boolean supports(Class<? extends Position> positionClass) {
        return BY_CLASS.containsKey(positionClass);
    }

    /** Returns the shared factory for this layout in its default axis units. */
    public PositionFactory<?> getFactory() {
        return factory;
    }

    Position create(CoordinateDomain domain, double[] coordinates, int offset) {
        return reader.read(domain, coordinates, offset);
    }

    /** Reads one complete position in class-default units, starting at an ordinate offset. */
    public Position read(double[] data, int offset) {
        Objects.checkFromIndexSize(offset, dimension, data.length);
        return create(factory.domain(), data, offset);
    }

    @FunctionalInterface
    private interface Reader<P extends Position> {
        P read(CoordinateDomain domain, double[] coordinates, int offset);
    }

    record Factory<P extends Position>(PositionType type, Class<P> forClass, CoordinateDomain domain)
            implements PositionFactory<P> {
        Factory<P> inDomain(CoordinateDomain units) {
            return new Factory<>(type, forClass, units);
        }

        P read(double[] data, int offset) {
            return forClass.cast(type.create(domain, data, offset));
        }

        @Override
        public P mkPosition(double... coordinates) {
            // The class-default C3D factory historically accepts XY and supplies zero height.
            boolean defaultHeight = type == C3D && domain.equals(CoordinateDomain.CARTESIAN)
                    && coordinates.length == 2;
            if (coordinates.length != 0 && coordinates.length < type.dimension && !defaultHeight) {
                throw new IllegalArgumentException("Too few ordinates for " + forClass.getSimpleName());
            }
            return read(defaultHeight ? new double[]{coordinates[0], coordinates[1], 0} : coordinates, 0);
        }

        @Override public int getCoordinateDimension() { return type.dimension; }
        @Override public boolean hasZComponent() { return type.hasZ; }
        @Override public boolean hasMComponent() { return type.hasM; }
        @Override public int getMComponentIndex() { return type.hasM ? type.dimension - 1 : -1; }
    }
}
