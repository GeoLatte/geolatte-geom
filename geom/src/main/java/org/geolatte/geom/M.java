package org.geolatte.geom;

/**
 * A one-dimensional position holding a measure along a linear feature.
 * {@link org.geolatte.geom.crs.LinearCoordinateReferenceSystem} uses {@code M.class} as its
 * position type token. Standalone values can be constructed directly. The built-in
 * {@link PositionType} factories cover only layouts with horizontal axes.
 */
public class M extends Position {

    private final double value;
    // the ordinate of a non-empty position may itself be NaN
    private final boolean empty;

    /**
     * Constructs an empty measure position.
     */
    public M() {
        this.value = Double.NaN;
        this.empty = true;
    }

    /**
     * Constructs a position with the given measure.
     *
     * @param value the measure
     */
    public M(double value) {
        this.value = value;
        this.empty = false;
    }


    /** @return the measure, or NaN for an empty position */
    public double getValue() {
        return value;
    }

    @Override
    public int getCoordinateDimension() {
        return 1;
    }

    @Override
    public boolean isEmpty() {
        return empty;
    }

    @Override
    public double getCoordinate(int idx) {
        if (empty) return Double.NaN;
        if (idx != 0) throw noSuchCoordinate(idx, 1);
        return value;
    }

}
