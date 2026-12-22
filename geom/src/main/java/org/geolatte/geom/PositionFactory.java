package org.geolatte.geom;

import java.io.Serializable;

/**
 * Created by Karel Maesen, Geovise BVBA on 28/11/14.
 */
public interface PositionFactory<P extends Position> extends Serializable {

    public Class<P> forClass();

    public int getCoordinateDimension();

    /**
     * Creates a position in normalized axis order. The built-in class-only geographic factories
     * use degrees. A factory obtained from a CRS-aware sequence uses that sequence's horizontal
     * axis units, with the angular limits specified by {@link G2D}.
     */
    public P mkPosition(double... coordinates);

    //the next three methods are required for interoperability with JTS coordinates

    public boolean hasZComponent();

    public boolean hasMComponent();

    public int getMComponentIndex();


}
