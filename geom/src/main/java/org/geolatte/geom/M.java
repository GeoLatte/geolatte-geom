package org.geolatte.geom;

/**
 * A one-dimensional position holding a measure along a linear feature.
 * {@link org.geolatte.geom.crs.LinearCoordinateReferenceSystem} uses {@code M.class} as its
 * position type token. Standalone values can be constructed directly. The built-in
 * {@link PositionType} factories cover only layouts with horizontal axes.
 */
public class M extends Position {

    /**
     * Constructs an empty measure position.
     */
    public M() {
        super();
    }

    /**
     * Constructs a position with the given measure.
     *
     * @param value the measure
     */
    public M(double value) {
        super(value);
    }

    /**
     * Constructs a position from its ordinates.
     *
     * @param coords the measure at index zero, or an empty array for an empty position
     */
    protected M(double... coords) {
        super(coords);
    }

    /** @return the measure, or NaN for an empty position */
    public double getValue() {
        return getCoordinate(0);
    }

    @Override
    public int getCoordinateDimension() {
        return 1;
    }


}
