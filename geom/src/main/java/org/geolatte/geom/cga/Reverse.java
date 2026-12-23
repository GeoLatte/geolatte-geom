package org.geolatte.geom.cga;

import java.util.List;
import java.util.ArrayList;
import org.geolatte.geom.*;

/**
 * The reverse of a geometry: the same geometry with its positions in reverse order.
 *
 * <p>A point is returned as it is, and a line string (or linear ring) gets its positions in reverse order. A polygon
 * keeps its exterior ring first and its interior rings in their order, each ring with its positions in reverse
 * order, so that the polygon stays the same (its rings change orientation). A collection gets its elements in
 * reverse order, each element reversed, so that the positions of the collection as a whole are in reverse order. An
 * empty geometry is returned as it is.</p>
 */
public final class Reverse {

    private Reverse() {
    }

    /**
     * @param geometry the geometry to reverse
     * @return a geometry of the same type and coordinate reference system, with the positions in reverse order
     */
    @SuppressWarnings("unchecked")
    public static <P extends Position, G extends Geometry<P>> G of(G geometry) {
        if (geometry.isEmpty() || geometry instanceof Point) return geometry;
        if (geometry instanceof LineString) {
            return (G) Geometries.mkGeometry(geometry.getClass(), geometry.getPositions().reverse(),
                    geometry.getCoordinateReferenceSystem());
        }
        if ( geometry instanceof Polygon<P> polygon ) {
            List<LinearRing<P>> rings = new ArrayList<>(polygon.getNumGeometries());
            for (LinearRing<P> ring : polygon) rings.add(of(ring));
            return (G) Geometries.mkPolygon(rings);
        }
        AbstractGeometryCollection<P, ?> collection = (AbstractGeometryCollection<P, ?>) geometry;
        List<? extends Geometry<P>> elements = collection.components();
        int n = elements.size();
        List<Geometry<P>> reversed = new ArrayList<>(n);
        for (int i = 0; i < n; i++) reversed.add(of(elements.get(n - 1 - i)));
        return (G) Geometries.mkGeometry(geometry.getClass(), reversed);
    }
}
