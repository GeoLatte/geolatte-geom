package org.geolatte.geom;

import org.geolatte.geom.crs.CoordinateReferenceSystem;

import java.util.List;

/**
 * Created by Karel Maesen, Geovise BVBA on 2019-07-29.
 */
public class GeometryCollection<P extends Position>  extends AbstractGeometryCollection<P, Geometry<P>> {


    @SafeVarargs
    public GeometryCollection(Geometry<P>... geoms) {
        super(geoms);
    }

    /**
     * Constructs a <code>GeometryCollection</code> from the specified geometries, in the order of the list.
     *
     * @param geoms the elements of the constructed <code>GeometryCollection</code>
     * @throws IllegalArgumentException if the list is empty. Use the CRS constructor for an empty instance.
     */
    public GeometryCollection(List<? extends Geometry<P>> geoms) {
        super(geoms);
    }

    public GeometryCollection(CoordinateReferenceSystem<P> crs) {
        super(crs);
    }

    @Override
    public <Q extends Position> GeometryCollection<Q> as(Class<Q> castToType) {
        return (GeometryCollection<Q>) super.as(castToType);
    }
}
