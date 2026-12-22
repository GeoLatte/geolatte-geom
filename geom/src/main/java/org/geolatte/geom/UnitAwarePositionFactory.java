package org.geolatte.geom;

/** Materializes built-in positions in the axis units of their source sequence. */
record UnitAwarePositionFactory<P extends Position>(PositionFactory<P> base, CoordinateDomain units)
        implements PositionFactory<P> {

    @Override
    public P mkPosition(double... coordinates) {
        if (coordinates.length != 0 && coordinates.length < getCoordinateDimension()) {
            throw new IllegalArgumentException("Too few ordinates for " + forClass().getSimpleName());
        }
        Class<P> type = forClass();
        if (type == C2D.class) return type.cast(new C2D(units, coordinates));
        if (type == C3D.class) return type.cast(new C3D(units, coordinates));
        if (type == C2DM.class) return type.cast(new C2DM(units, coordinates));
        if (type == C3DM.class) return type.cast(new C3DM(units, coordinates));
        if (type == G2D.class) return type.cast(new G2D(units, coordinates));
        if (type == G3D.class) return type.cast(new G3D(units, coordinates));
        if (type == G2DM.class) return type.cast(new G2DM(units, coordinates));
        if (type == G3DM.class) return type.cast(new G3DM(units, coordinates));
        throw new IllegalArgumentException("Unsupported position type: " + type);
    }

    @Override
    public Class<P> forClass() {
        return base.forClass();
    }

    @Override
    public int getCoordinateDimension() {
        return base.getCoordinateDimension();
    }

    @Override
    public boolean hasZComponent() {
        return base.hasZComponent();
    }

    @Override
    public boolean hasMComponent() {
        return base.hasMComponent();
    }

    @Override
    public int getMComponentIndex() {
        return base.getMComponentIndex();
    }
}
