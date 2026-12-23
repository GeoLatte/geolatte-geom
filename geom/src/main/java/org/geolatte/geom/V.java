package org.geolatte.geom;

/**
 * A one-dimensional position holding a vertical ordinate.
 * {@link org.geolatte.geom.crs.VerticalCoordinateReferenceSystem} uses {@code V.class} as its
 * position type token. Standalone values can be constructed directly. The built-in
 * {@link PositionType} factories cover only layouts with horizontal axes.
 */
public class V extends Position {

    /**
     * Constructs an empty vertical position.
     */
    public V() {
        super();
    }

    /**
     * Constructs a position with the given vertical ordinate.
     *
     * @param value the vertical ordinate
     */
    public V(double value) {
        super(value);
    }

    /**
     * Constructs a position from its ordinates.
     *
     * @param coords the vertical ordinate at index zero, or an empty array for an empty position
     */
    protected V(double... coords) {
        super(coords);
    }

    /** @return the vertical ordinate, or NaN for an empty position */
    public double getValue() {
        return getCoordinate(0);
    }

    @Override
    public int getCoordinateDimension() {
        return 1;
    }
}
