package org.geolatte.geom;

import org.geolatte.geom.crs.CoordinateReferenceSystem;

import java.io.Serializable;

/**
 * Created by Karel Maesen, Geovise BVBA on 28/11/14.
 */
public interface PositionFactory<P extends Position> extends Serializable {

    public Class<P> forClass();

    public int getCoordinateDimension();

    /**
     * Creates a position in normalized axis order. Class-only factories use degrees for
     * geographic longitude and latitude, and metres for Cartesian X/Y, height and measure.
     * CRS-aware factories use each axis's unit. See {@link G2D} for angular limits.
     */
    public P mkPosition(double... coordinates);

    /** Returns this factory or a factory adapted to the axis units of the given CRS. */
    default PositionFactory<P> withUnitsOf(CoordinateReferenceSystem<P> crs) {
        if (forClass() != crs.getPositionClass()) {
            throw new IllegalArgumentException("Factory and CRS position classes differ");
        }
        return Positions.inUnits(this, CoordinateDomain.fromAxes(crs));
    }

    //the next three methods are required for interoperability with JTS coordinates

    public boolean hasZComponent();

    public boolean hasMComponent();

    public int getMComponentIndex();


}
